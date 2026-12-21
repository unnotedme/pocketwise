'use client';

import { addMonths, formatDate, startOfMonth, type Budget } from '@pocketwise/types';
import { ChevronLeft, ChevronRight, Plus, Target } from 'lucide-react';
import { useState } from 'react';
import { BudgetForm } from '@/components/plans/budget-form';
import { ProgressBar } from '@/components/plans/progress-bar';
import { Alert } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { Dialog, DialogContent } from '@/components/ui/dialog';
import { EmptyState } from '@/components/ui/empty-state';
import { PageHeader } from '@/components/ui/page-header';
import { Spinner } from '@/components/ui/spinner';
import { money, useLocale, useToday } from '@/lib/format';
import { useBudgets, useMyHousehold } from '@/lib/queries';

const STATE_LABEL = { ON_TRACK: 'On track', NEARING: 'Getting close', OVER: 'Over' } as const;

export default function BudgetsPage() {
  const today = useToday();
  const locale = useLocale();
  const [month, setMonth] = useState(startOfMonth(today));
  const ym = month.slice(0, 7);
  const { data, isLoading, error, isFetching } = useBudgets(ym);
  const household = useMyHousehold().data?.household ?? null;
  const [editing, setEditing] = useState<Budget | 'new' | null>(null);
  const personal = (data ?? []).filter((b) => b.scope === 'PERSONAL');
  const shared = (data ?? []).filter((b) => b.scope === 'HOUSEHOLD');
  const monthLabel = formatDate(month, locale, { month: 'long', year: 'numeric' });

  return (
    <>
      <PageHeader
        title="Budgets"
        description="Monthly limits for your spending, with a clear view of where each one stands."
        actions={<Button onClick={() => setEditing('new')}><Plus className="h-4 w-4" aria-hidden /> Add budget</Button>}
      />
      <Card className="mb-4 flex items-center justify-between gap-2 p-3">
        <Button variant="ghost" size="icon" aria-label="Previous month" onClick={() => setMonth(addMonths(month, -1))}>
          <ChevronLeft className="h-5 w-5" aria-hidden />
        </Button>
        <h2 className="text-base font-semibold" aria-live="polite">{monthLabel}</h2>
        <Button variant="ghost" size="icon" aria-label="Next month" disabled={month >= startOfMonth(today)} onClick={() => setMonth(addMonths(month, 1))}>
          <ChevronRight className="h-5 w-5" aria-hidden />
        </Button>
      </Card>
      {error && <Alert tone="error">We couldn’t load your budgets. Please try again.</Alert>}
      {isLoading && <Spinner label="Loading budgets" />}
      {data && data.length === 0 && (
        <EmptyState
          icon={Target}
          title="Set your first budget"
          description="Pick a category you’d like to keep an eye on, like groceries or dining out, or set one amount for all your spending."
          action={<Button onClick={() => setEditing('new')}>Add budget</Button>}
        />
      )}
      <div className={isFetching ? 'opacity-70 transition-opacity' : undefined}>
        {personal.length > 0 && <BudgetList title="My budgets" budgets={personal} onEdit={setEditing} />}
        {shared.length > 0 && (
          <BudgetList
            title={`${household?.name ?? 'Household'} budgets`}
            note="Counts every member’s shared spending. Anyone in the household can change these."
            budgets={shared}
            onEdit={setEditing}
          />
        )}
      </div>
      <Dialog open={editing !== null} onOpenChange={(o) => !o && setEditing(null)}>
        {editing !== null && (
          <DialogContent title={editing === 'new' ? 'Add a budget' : 'Edit budget'} className="max-w-lg">
            <BudgetForm budget={editing === 'new' ? undefined : editing} onDone={() => setEditing(null)} />
          </DialogContent>
        )}
      </Dialog>
    </>
  );
}

function BudgetList({ title, note, budgets, onEdit }: { title: string; note?: string; budgets: Budget[]; onEdit: (b: Budget) => void }) {
  return (
    <section className="mb-6" aria-label={title}>
      <h2 className="mb-1 text-lg">{title}</h2>
      {note && <p className="mb-3 text-sm text-text-secondary">{note}</p>}
      <ul className="grid gap-3 sm:grid-cols-2">
        {budgets.map((b) => (
          <li key={b.id}>
            <Card className="flex h-full flex-col gap-3 p-4">
              <div className="flex items-start justify-between gap-2">
                <div>
                  <h3 className="font-semibold">{b.categoryName ?? 'All spending'}</h3>
                  <p className="text-sm text-text-secondary">
                    {money(b.spent, b.currency)} of {money(b.amount, b.currency)}
                  </p>
                </div>
                <Badge className={b.state === 'ON_TRACK' ? undefined : 'border border-border bg-background text-text-primary'}>
                  {STATE_LABEL[b.state]}
                </Badge>
              </div>
              <ProgressBar
                percent={b.percentUsed}
                label={`${b.categoryName ?? 'All spending'}: ${b.percentUsed}% used`}
                tone={b.state === 'OVER' ? 'over' : b.state === 'NEARING' ? 'nearing' : 'default'}
              />
              <p className="text-sm">{b.summary}</p>
              {b.editable && (
                <div className="mt-auto">
                  <Button size="sm" variant="ghost" onClick={() => onEdit(b)}>Edit</Button>
                </div>
              )}
            </Card>
          </li>
        ))}
      </ul>
    </section>
  );
}
