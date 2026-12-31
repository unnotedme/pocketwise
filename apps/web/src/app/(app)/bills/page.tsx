'use client';

import { addDays, describeSchedule, relativeDayInSentence, type Bill, type BillOccurrence, type RecordScope } from '@pocketwise/types';
import { Pause, Pencil, Play, Plus, Receipt, Trash2 } from 'lucide-react';
import { useState } from 'react';
import { Amount } from '@/components/finance/amount';
import { BillForm } from '@/components/finance/bill-form';
import { PaymentDialog, type PaymentTarget } from '@/components/finance/payment-dialog';
import { RecurringSuggestions } from '@/components/finance/recurring-suggestions';
import { BillStatusBadge } from '@/components/finance/status-badge';
import { Alert } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Dialog, DialogContent } from '@/components/ui/dialog';
import { EmptyState } from '@/components/ui/empty-state';
import { PageHeader } from '@/components/ui/page-header';
import { Segmented } from '@/components/ui/segmented';
import { Spinner } from '@/components/ui/spinner';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { useAuth } from '@/lib/auth-context';
import { money, useLocale, useToday } from '@/lib/format';
import { useBillOccurrences, useBills, useInvalidateFinance, useMyHousehold } from '@/lib/queries';

export default function BillsPage() {
  const today = useToday();
  const locale = useLocale();
  const { user } = useAuth();
  const household = useMyHousehold().data?.household ?? null;
  const [scopeChoice, setScope] = useState<RecordScope>('MINE');
  const scope: RecordScope = household ? scopeChoice : 'MINE';
  const bills = useBills(scope);
  const occurrences = useBillOccurrences(addDays(today, -90), addDays(today, 45), scope);
  const memberName = (id: string) =>
    id === user?.id ? 'you' : (household?.members.find((m) => m.userId === id)?.displayName ?? 'a former member');
  const invalidate = useInvalidateFinance();
  const [editing, setEditing] = useState<Bill | 'new' | null>(null);
  const [paying, setPaying] = useState<PaymentTarget | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [confirmDelete, setConfirmDelete] = useState<string | null>(null);

  const all = occurrences.data ?? [];
  const open = all.filter((o) => o.status === 'OVERDUE' || o.status === 'DUE' || o.status === 'UPCOMING');
  const recent = all.filter((o) => (o.status === 'PAID' || o.status === 'SKIPPED') && o.dueDate >= addDays(today, -31)).reverse();

  const act = async (fn: () => Promise<unknown>) => {
    setActionError(null);
    try {
      await fn();
      await invalidate();
    } catch (e) {
      setActionError(applyApiError(e));
    }
  };

  const pay = (o: BillOccurrence) =>
    setPaying({
      kind: 'bill',
      title: `Pay ${o.billName}`,
      description: `Due ${relativeDayInSentence(o.dueDate, today, locale)}. Enter less for a partial payment.`,
      defaultAmount: o.remainingAmount,
      accountId: o.accountId,
      submit: (v) => api.bills.pay(o.id, { amount: v.amount, paidOn: v.date, accountId: v.accountId, recordTransaction: v.recordTransaction }),
    });

  return (
    <>
      <PageHeader
        title="Bills"
        description="What’s coming up, what’s paid, and what each bill costs."
        actions={<Button onClick={() => setEditing('new')}><Plus className="h-4 w-4" aria-hidden /> Add bill</Button>}
      />
      {household && (
        <Segmented
          className="mb-6 w-fit max-w-full"
          legend="Show"
          hideLegend
          value={scope}
          options={[
            { value: 'MINE', label: 'Bills I pay' },
            { value: 'HOUSEHOLD', label: `All shared in ${household.name}` },
          ]}
          onChange={setScope}
        />
      )}
      {actionError && <Alert tone="error" className="mb-4">{actionError}</Alert>}
      {(bills.error || occurrences.error) && <Alert tone="error" className="mb-4">We couldn’t load your bills. Please try again.</Alert>}
      {(bills.isLoading || occurrences.isLoading) && <Spinner label="Loading bills" />}
      {scope === 'MINE' && <RecurringSuggestions />}

      {bills.data && bills.data.length === 0 && scope === 'HOUSEHOLD' && (
        <EmptyState icon={Receipt} title="No shared bills yet" description="Tick “Share this bill” when you add or edit a bill and it shows up here for everyone." />
      )}
      {bills.data && bills.data.length === 0 && scope === 'MINE' && (
        <EmptyState
          icon={Receipt}
          title="Add your regular bills"
          description="Rent, phone, insurance, subscriptions… Bills due before your next payday are set aside in your available-to-spend estimate."
          action={<Button onClick={() => setEditing('new')}>Add bill</Button>}
        />
      )}

      {open.length > 0 && (
        <Card flat className="mb-8">
          <CardHeader>
            <CardTitle>Coming up</CardTitle>
            <CardDescription>Unpaid bills in the next 45 days, and any still open from the last 90.</CardDescription>
          </CardHeader>
          <ul className="divide-y divide-border">
            {open.map((o) => (
              <OccurrenceRow key={o.id} o={o} today={today} locale={locale} onPay={() => pay(o)} act={act} me={user?.id} memberName={memberName} />
            ))}
          </ul>
        </Card>
      )}

      {recent.length > 0 && (
        <Card flat className="mb-8">
          <CardHeader>
            <CardTitle>Recently paid or skipped</CardTitle>
          </CardHeader>
          <ul className="divide-y divide-border">
            {recent.map((o) => (
              <OccurrenceRow key={o.id} o={o} today={today} locale={locale} onPay={() => pay(o)} act={act} me={user?.id} memberName={memberName} />
            ))}
          </ul>
        </Card>
      )}

      {bills.data && bills.data.length > 0 && (
        <section aria-labelledby="all-bills" className="border-t border-border pt-6">
          <h2 id="all-bills" className="mb-2 text-base">All bills</h2>
          <ul className="divide-y divide-border">
            {bills.data.map((b) => (
              <li key={b.id}>
                <div className="flex flex-col gap-1 py-2.5 sm:flex-row sm:items-center sm:justify-between sm:gap-3">
                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <h3 className="font-medium">{b.name}</h3>
                      {b.autopay && <Badge tone="neutral">Autopay</Badge>}
                      {b.ownership === 'SHARED' && <Badge tone="neutral">Shared</Badge>}
                      {b.status === 'CANCELLED' && <Badge tone="neutral">Stopped</Badge>}
                    </div>
                    <p className="text-sm text-text-secondary">
                      {describeSchedule(b.schedule, locale)}
                      {' · '}
                      {b.nextDueDate ? `next due ${relativeDayInSentence(b.nextDueDate, today, locale)}` : 'no upcoming due dates'}
                      {b.ownership === 'SHARED' && ` · added by ${memberName(b.ownerUserId)}, paid by ${memberName(b.responsibleUserId)}`}
                    </p>
                    {confirmDelete === b.id && <p className="text-sm">Delete this bill? Paid bills stay in your history.</p>}
                  </div>
                  <div className="flex items-center justify-between gap-3">
                    <Amount value={b.amount} currency={b.currency} className="font-medium" />
                    {b.editable && (
                      <div className="flex gap-1">
                        {confirmDelete === b.id ? (
                          <>
                            <Button size="sm" variant="danger" onClick={() => act(async () => { await api.bills.remove(b.id); setConfirmDelete(null); })}>Delete {b.name}</Button>
                            <Button size="sm" variant="ghost" onClick={() => setConfirmDelete(null)}>Keep</Button>
                          </>
                        ) : (
                          <>
                            <Button size="icon" variant="ghost" title="Edit" aria-label={`Edit ${b.name}`} onClick={() => setEditing(b)}><Pencil className="h-4 w-4" aria-hidden /></Button>
                            {b.status === 'ACTIVE' ? (
                              <Button size="icon" variant="ghost" title="Stop" aria-label={`Stop ${b.name}`} onClick={() => act(() => api.bills.cancel(b.id))}><Pause className="h-4 w-4" aria-hidden /></Button>
                            ) : (
                              <Button size="icon" variant="ghost" title="Resume" aria-label={`Resume ${b.name}`} onClick={() => act(() => api.bills.reactivate(b.id))}><Play className="h-4 w-4" aria-hidden /></Button>
                            )}
                            <Button size="icon" variant="ghost" title="Delete" aria-label={`Delete ${b.name}`} onClick={() => setConfirmDelete(b.id)}><Trash2 className="h-4 w-4" aria-hidden /></Button>
                          </>
                        )}
                      </div>
                    )}
                  </div>
                </div>
              </li>
            ))}
          </ul>
        </section>
      )}

      <Dialog open={editing !== null} onOpenChange={(o) => !o && setEditing(null)}>
        {editing !== null && (
          <DialogContent title={editing === 'new' ? 'Add a bill' : `Edit ${editing.name}`} className="max-w-xl">
            <BillForm bill={editing === 'new' ? undefined : editing} onDone={() => setEditing(null)} />
          </DialogContent>
        )}
      </Dialog>
      <PaymentDialog target={paying} onClose={() => setPaying(null)} />
    </>
  );
}

function OccurrenceRow({
  o,
  today,
  locale,
  onPay,
  act,
  me,
  memberName,
}: {
  o: BillOccurrence;
  today: string;
  locale: string;
  onPay: () => void;
  act: (fn: () => Promise<unknown>) => Promise<void>;
  me: string | undefined;
  memberName: (userId: string) => string;
}) {
  const lastPayment = o.payments.at(-1);
  const shared = o.ownership === 'SHARED';
  const partial = o.paidAmount !== '0.00' && o.status !== 'PAID';
  const unpaid = o.status === 'OVERDUE' || o.status === 'DUE' || o.status === 'UPCOMING';
  return (
    <li className="flex flex-col gap-2 py-2.5 sm:flex-row sm:items-center sm:justify-between">
      <div className="min-w-0">
        <div className="flex flex-wrap items-center gap-2">
          <span className="font-medium">{o.billName}</span>
          <BillStatusBadge status={o.status} />
          {o.autopay && unpaid && <Badge>Autopay</Badge>}
        </div>
        <p className="text-sm text-text-secondary">
          Due {relativeDayInSentence(o.dueDate, today, locale)}
          {partial && ` · ${money(o.paidAmount, o.currency)} paid, ${money(o.remainingAmount, o.currency)} left`}
          {shared && ` · shared, ${o.responsibleUserId === me ? 'you pay' : `${memberName(o.responsibleUserId)} pays`}`}
          {shared && lastPayment && lastPayment.paidByUserId !== me && ` · paid by ${memberName(lastPayment.paidByUserId)}`}
        </p>
      </div>
      <div className="flex flex-wrap items-center gap-2 sm:justify-end">
        <Amount value={o.amount} currency={o.currency} className="mr-2 font-medium" />
        {unpaid && (
          <>
            <Button size="sm" variant="outline" onClick={onPay}>Mark paid</Button>
            {o.paidAmount === '0.00' && o.editable && (
              <Button size="sm" variant="ghost" onClick={() => act(() => api.bills.skip(o.id))}>Skip</Button>
            )}
          </>
        )}
        {o.status === 'SKIPPED' && o.editable && <Button size="sm" variant="ghost" onClick={() => act(() => api.bills.unskip(o.id))}>Undo skip</Button>}
        {lastPayment && lastPayment.paidByUserId === me && (
          <Button size="sm" variant="ghost" onClick={() => act(() => api.bills.undoPayment(lastPayment.id))}>
            Undo payment
          </Button>
        )}
      </div>
    </li>
  );
}
