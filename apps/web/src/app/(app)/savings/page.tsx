'use client';

import { formatDate, type SavingsGoal } from '@pocketwise/types';
import { PiggyBank, Plus } from 'lucide-react';
import { useState } from 'react';
import { ContributionForm, GoalForm } from '@/components/plans/goal-forms';
import { ProgressBar } from '@/components/plans/progress-bar';
import { Alert } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { Dialog, DialogContent } from '@/components/ui/dialog';
import { EmptyState } from '@/components/ui/empty-state';
import { PageHeader } from '@/components/ui/page-header';
import { Spinner } from '@/components/ui/spinner';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { money, useLocale } from '@/lib/format';
import { useGoals, useInvalidateFinance, useMyHousehold } from '@/lib/queries';

export default function SavingsPage() {
  const { data, isLoading, error } = useGoals();
  const household = useMyHousehold().data?.household ?? null;
  const [editing, setEditing] = useState<SavingsGoal | 'new' | null>(null);
  const [contributing, setContributing] = useState<SavingsGoal | null>(null);
  const personal = (data ?? []).filter((g) => g.scope === 'PERSONAL');
  const shared = (data ?? []).filter((g) => g.scope === 'HOUSEHOLD');

  return (
    <>
      <PageHeader
        title="Savings goals"
        description="Save toward what matters and see your progress add up."
        actions={<Button onClick={() => setEditing('new')}><Plus className="h-4 w-4" aria-hidden /> Add goal</Button>}
      />
      {error && <Alert tone="error">We couldn’t load your goals. Please try again.</Alert>}
      {isLoading && <Spinner label="Loading goals" />}
      {data && data.length === 0 && (
        <EmptyState
          icon={PiggyBank}
          title="Start a savings goal"
          description="An emergency fund, a trip, a new laptop… Add a monthly plan and we’ll set it aside in your available-to-spend."
          action={<Button onClick={() => setEditing('new')}>Add goal</Button>}
        />
      )}
      {personal.length > 0 && <GoalList title="My goals" goals={personal} onEdit={setEditing} onContribute={setContributing} />}
      {shared.length > 0 && (
        <GoalList
          title={`${household?.name ?? 'Household'} goals`}
          note="Every member can add to these."
          goals={shared}
          onEdit={setEditing}
          onContribute={setContributing}
        />
      )}
      <Dialog open={editing !== null} onOpenChange={(o) => !o && setEditing(null)}>
        {editing !== null && (
          <DialogContent title={editing === 'new' ? 'Add a savings goal' : `Edit ${editing.name}`} className="max-w-lg">
            <GoalForm goal={editing === 'new' ? undefined : editing} onDone={() => setEditing(null)} />
          </DialogContent>
        )}
      </Dialog>
      <Dialog open={contributing !== null} onOpenChange={(o) => !o && setContributing(null)}>
        {contributing && (
          <DialogContent title={`Add to ${contributing.name}`} className="max-w-md">
            <ContributionForm goal={contributing} onDone={() => setContributing(null)} />
          </DialogContent>
        )}
      </Dialog>
    </>
  );
}

function GoalList({
  title,
  note,
  goals,
  onEdit,
  onContribute,
}: {
  title: string;
  note?: string;
  goals: SavingsGoal[];
  onEdit: (g: SavingsGoal) => void;
  onContribute: (g: SavingsGoal) => void;
}) {
  const locale = useLocale();
  const invalidate = useInvalidateFinance();
  const [actionError, setActionError] = useState<string | null>(null);
  return (
    <section className="mb-6" aria-label={title}>
      <h2 className="mb-1 text-base">{title}</h2>
      {note && <p className="mb-3 text-sm text-text-secondary">{note}</p>}
      {actionError && <Alert tone="error" className="mb-3">{actionError}</Alert>}
      <ul className="grid gap-3 sm:grid-cols-2">
        {goals.map((g) => (
          <li key={g.id}>
            <Card className="flex h-full flex-col gap-3 p-4">
              <div className="flex items-start justify-between gap-2">
                <div>
                  <h3 className="font-semibold">{g.name}</h3>
                  <p className="text-sm text-text-secondary">
                    {money(g.savedAmount, g.currency)} of {money(g.targetAmount, g.currency)}
                    {g.targetDate && ` · by ${formatDate(g.targetDate, locale, { month: 'long', year: 'numeric' })}`}
                  </p>
                </div>
                {g.reached && <Badge>Reached</Badge>}
              </div>
              <ProgressBar percent={g.percentComplete} label={`${g.name}: ${g.percentComplete}% saved`} />
              <p className="text-sm">
                {g.reached
                  ? 'You’ve reached this goal.'
                  : `${money(g.remainingAmount, g.currency)} to go.`}
                {g.plannedMonthlyContribution &&
                  ` Plan: ${money(g.plannedMonthlyContribution, g.currency)} a month, ${money(g.contributedThisMonth, g.currency)} so far this month.`}
                {!g.reached && g.suggestedMonthly &&
                  ` About ${money(g.suggestedMonthly, g.currency)} a month would get you there on time.`}
              </p>
              {g.recentContributions.length > 0 && (
                <details className="text-sm">
                  <summary className="cursor-pointer text-text-secondary">Recent activity</summary>
                  <ul className="mt-2 flex flex-col gap-1">
                    {g.recentContributions.map((c) => (
                      <li key={c.id} className="flex items-center justify-between gap-2">
                        <span>
                          {formatDate(c.contributedOn, locale, { month: 'short', day: 'numeric' })}
                          {g.scope === 'HOUSEHOLD' && ` · ${c.userName}`}
                          {c.note && ` · ${c.note}`}
                        </span>
                        <span className="flex items-center gap-2 tabular-nums">
                          {c.amount.startsWith('-') ? `−${money(c.amount.slice(1), g.currency)}` : money(c.amount, g.currency)}
                          {c.mine && (
                            <Button
                              size="sm"
                              variant="ghost"
                              aria-label={`Undo ${money(c.amount.replace('-', ''), g.currency)} on ${c.contributedOn}`}
                              onClick={async () => {
                                setActionError(null);
                                try {
                                  await api.goals.removeContribution(c.id);
                                  await invalidate();
                                } catch (e) {
                                  setActionError(applyApiError(e));
                                }
                              }}
                            >
                              Undo
                            </Button>
                          )}
                        </span>
                      </li>
                    ))}
                  </ul>
                </details>
              )}
              <div className="mt-auto flex flex-wrap gap-1 pt-1">
                <Button size="sm" onClick={() => onContribute(g)}>Add money</Button>
                {g.editable && <Button size="sm" variant="ghost" onClick={() => onEdit(g)}>Edit</Button>}
              </div>
            </Card>
          </li>
        ))}
      </ul>
    </section>
  );
}
