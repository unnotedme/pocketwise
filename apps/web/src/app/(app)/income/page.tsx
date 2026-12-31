'use client';

import { INCOME_TYPE_LABELS, addDays, describeSchedule, relativeDay, relativeDayInSentence, type IncomeOccurrence, type IncomeSource } from '@pocketwise/types';
import { Pencil, Plus, Trash2, Wallet } from 'lucide-react';
import { useState } from 'react';
import { Amount } from '@/components/finance/amount';
import { IncomeForm } from '@/components/finance/income-form';
import { PaymentDialog, type PaymentTarget } from '@/components/finance/payment-dialog';
import { IncomeStatusBadge } from '@/components/finance/status-badge';
import { Alert } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Dialog, DialogContent } from '@/components/ui/dialog';
import { EmptyState } from '@/components/ui/empty-state';
import { PageHeader } from '@/components/ui/page-header';
import { Spinner } from '@/components/ui/spinner';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { useLocale, useToday } from '@/lib/format';
import { useIncomeOccurrences, useIncomeSources, useInvalidateFinance } from '@/lib/queries';

export default function IncomePage() {
  const today = useToday();
  const locale = useLocale();
  const from = addDays(today, -30);
  const to = addDays(today, 60);
  const sources = useIncomeSources();
  const occurrences = useIncomeOccurrences(from, to);
  const invalidate = useInvalidateFinance();
  const [editing, setEditing] = useState<IncomeSource | 'new' | null>(null);
  const [paying, setPaying] = useState<PaymentTarget | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [confirmDelete, setConfirmDelete] = useState<string | null>(null);

  // Actionable first: anything still expected (including late ones), plus last week's settled paydays.
  const visible = (occurrences.data ?? []).filter((o) => o.status === 'EXPECTED' || o.expectedDate >= addDays(today, -7));

  const act = async (fn: () => Promise<unknown>) => {
    setActionError(null);
    try {
      await fn();
      await invalidate();
    } catch (e) {
      setActionError(applyApiError(e));
    }
  };

  const receive = (o: IncomeOccurrence) =>
    setPaying({
      kind: 'income',
      title: `Confirm ${o.sourceName}`,
      description: `Expected ${relativeDayInSentence(o.expectedDate, today, locale)}. Change the amount if it was different.`,
      defaultAmount: o.expectedAmount,
      accountId: o.accountId,
      submit: (v) => api.income.receive(o.id, { amount: v.amount, receivedOn: v.date, accountId: v.accountId, recordTransaction: v.recordTransaction }),
    });

  return (
    <>
      <PageHeader
        title="Income"
        description="Expected paydays stay separate from money you’ve actually received."
        actions={<Button onClick={() => setEditing('new')}><Plus className="h-4 w-4" aria-hidden /> Add income</Button>}
      />
      {actionError && <Alert tone="error" className="mb-4">{actionError}</Alert>}
      {(sources.error || occurrences.error) && <Alert tone="error" className="mb-4">We couldn’t load your income. Please try again.</Alert>}
      {(sources.isLoading || occurrences.isLoading) && <Spinner label="Loading income" />}

      {sources.data && sources.data.length === 0 && (
        <EmptyState
          icon={Wallet}
          title="Add your income"
          description="Tell us how much you usually get and when. We’ll lay out your upcoming paydays and use them to estimate what you can spend."
          action={<Button onClick={() => setEditing('new')}>Add income</Button>}
        />
      )}

      {visible.length > 0 && (
        <Card flat className="mb-8">
          <CardHeader>
            <CardTitle>Paydays</CardTitle>
            <CardDescription>Confirm each payday when the money arrives.</CardDescription>
          </CardHeader>
          <ul className="divide-y divide-border">
            {visible.map((o) => (
              <li key={o.id} className="flex flex-col gap-2 py-2.5 sm:flex-row sm:items-center sm:justify-between">
                <div className="min-w-0">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="font-medium">{o.sourceName}</span>
                    <IncomeStatusBadge status={o.status} late={o.late} />
                  </div>
                  <p className="text-sm text-text-secondary">
                    {relativeDay(o.expectedDate, today, locale)}
                    {o.status === 'RECEIVED' && o.receivedOn ? ` · received ${relativeDayInSentence(o.receivedOn, today, locale)}` : ''}
                  </p>
                </div>
                <div className="flex flex-wrap items-center gap-2 sm:justify-end">
                  <Amount
                    value={o.status === 'RECEIVED' && o.receivedAmount ? o.receivedAmount : o.expectedAmount}
                    currency={o.currency}
                    direction={o.status === 'RECEIVED' ? 'CREDIT' : undefined}
                    className="mr-2 font-medium"
                  />
                  {o.status === 'EXPECTED' && o.expectedDate <= addDays(today, 3) && (
                    <>
                      <Button size="sm" variant="outline" onClick={() => receive(o)}>Mark received</Button>
                      {o.expectedDate <= today && (
                        <Button size="sm" variant="ghost" onClick={() => act(() => api.income.miss(o.id))}>Didn’t arrive</Button>
                      )}
                    </>
                  )}
                  {o.status !== 'EXPECTED' && (
                    <Button size="sm" variant="ghost" onClick={() => act(() => api.income.reset(o.id))}>Undo</Button>
                  )}
                </div>
              </li>
            ))}
          </ul>
        </Card>
      )}

      {sources.data && sources.data.length > 0 && (
        <section aria-labelledby="income-sources" className="border-t border-border pt-6">
          <h2 id="income-sources" className="mb-2 text-base">Income sources</h2>
          <ul className="divide-y divide-border">
            {sources.data.map((s) => (
              <li key={s.id}>
                <div className="flex flex-col gap-1 py-2.5 sm:flex-row sm:items-center sm:justify-between sm:gap-3">
                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <h3 className="font-medium">{s.name}</h3>
                      <span className="text-sm text-text-secondary">{INCOME_TYPE_LABELS[s.type]}</span>
                      {!s.active && <Badge tone="neutral">Paused</Badge>}
                    </div>
                    <p className="text-sm text-text-secondary">
                      {describeSchedule(s.schedule, locale)}
                      {' · '}
                      {s.nextExpectedDate ? `next ${relativeDayInSentence(s.nextExpectedDate, today, locale)}` : 'no upcoming paydays'}
                    </p>
                    {confirmDelete === s.id && <p className="text-sm">Delete this income? Received paydays stay in your history.</p>}
                  </div>
                  <div className="flex items-center justify-between gap-3">
                    <p className="sm:text-right">
                      <Amount value={s.amount} currency={s.currency} className="font-medium" />
                      <span className="block text-xs text-text-secondary">{s.amountBasis === 'NET' ? 'take-home' : 'before deductions'}</span>
                    </p>
                    <div className="flex gap-1">
                      {confirmDelete === s.id ? (
                        <>
                          <Button size="sm" variant="danger" onClick={() => act(async () => { await api.income.remove(s.id); setConfirmDelete(null); })}>Delete {s.name}</Button>
                          <Button size="sm" variant="ghost" onClick={() => setConfirmDelete(null)}>Keep</Button>
                        </>
                      ) : (
                        <>
                          <Button size="icon" variant="ghost" title="Edit" aria-label={`Edit ${s.name}`} onClick={() => setEditing(s)}><Pencil className="h-4 w-4" aria-hidden /></Button>
                          <Button size="icon" variant="ghost" title="Delete" aria-label={`Delete ${s.name}`} onClick={() => setConfirmDelete(s.id)}><Trash2 className="h-4 w-4" aria-hidden /></Button>
                        </>
                      )}
                    </div>
                  </div>
                </div>
              </li>
            ))}
          </ul>
        </section>
      )}

      <Dialog open={editing !== null} onOpenChange={(o) => !o && setEditing(null)}>
        {editing !== null && (
          <DialogContent title={editing === 'new' ? 'Add income' : `Edit ${editing.name}`} className="max-w-xl">
            <IncomeForm source={editing === 'new' ? undefined : editing} onDone={() => setEditing(null)} />
          </DialogContent>
        )}
      </Dialog>
      <PaymentDialog target={paying} onClose={() => setPaying(null)} />
    </>
  );
}
