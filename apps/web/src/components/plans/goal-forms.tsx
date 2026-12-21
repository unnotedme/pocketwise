'use client';

import { zodResolver } from '@hookform/resolvers/zod';
import type { PlanScope, SavingsGoal } from '@pocketwise/types';
import { goalContributionSchema, goalSchema, type GoalContributionInput, type GoalInput } from '@pocketwise/validation';
import { useState } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Segmented } from '@/components/ui/segmented';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { money, useToday } from '@/lib/format';
import { useInvalidateFinance, useMyHousehold } from '@/lib/queries';

export function GoalForm({ goal, onDone }: { goal?: SavingsGoal; onDone: () => void }) {
  const invalidate = useInvalidateFinance();
  const household = useMyHousehold().data?.household ?? null;
  const [formError, setFormError] = useState<string | null>(null);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const form = useForm<GoalInput>({
    resolver: zodResolver(goalSchema),
    defaultValues: {
      scope: goal?.scope ?? 'PERSONAL',
      name: goal?.name ?? '',
      targetAmount: goal?.targetAmount ?? '',
      targetDate: goal?.targetDate ?? '',
      plannedMonthlyContribution: goal?.plannedMonthlyContribution ?? '',
    },
  });
  const { register, handleSubmit, setValue, control, setError, formState: { errors, isSubmitting } } = form;
  const scope = (useWatch({ control, name: 'scope' }) ?? 'PERSONAL') as PlanScope;

  return (
    <form
      noValidate
      className="flex flex-col gap-4"
      onSubmit={handleSubmit(async (raw) => {
        setFormError(null);
        const v = goalSchema.parse(raw);
        const body = {
          scope: v.scope,
          name: v.name,
          targetAmount: v.targetAmount,
          targetDate: v.targetDate ?? null,
          plannedMonthlyContribution: v.plannedMonthlyContribution ?? null,
        };
        try {
          if (goal) await api.goals.update(goal.id, body);
          else await api.goals.create(body);
          await invalidate();
          onDone();
        } catch (e) {
          setFormError(applyApiError(e, setError));
        }
      })}
    >
      {formError && <Alert tone="error">{formError}</Alert>}
      {!goal && household && (
        <Segmented
          legend="Whose goal"
          value={scope}
          options={[
            { value: 'PERSONAL', label: 'Just mine' },
            { value: 'HOUSEHOLD', label: household.name },
          ]}
          onChange={(v) => setValue('scope', v, { shouldDirty: true })}
        />
      )}
      <Field label="Goal name" error={errors.name?.message}>
        <Input autoComplete="off" placeholder="e.g. Emergency fund" {...register('name')} />
      </Field>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Target amount" error={errors.targetAmount?.message}>
          <Input inputMode="decimal" autoComplete="off" placeholder="0.00" {...register('targetAmount')} />
        </Field>
        <Field label="Target date (optional)" error={errors.targetDate?.message}>
          <Input type="date" {...register('targetDate')} />
        </Field>
      </div>
      <Field
        label="Plan to save each month (optional)"
        error={errors.plannedMonthlyContribution?.message}
        hint={
          scope === 'PERSONAL'
            ? 'Until you’ve put this in for the month, it’s set aside from your available-to-spend.'
            : 'A shared target for the household. It isn’t taken from anyone’s available-to-spend.'
        }
      >
        <Input inputMode="decimal" autoComplete="off" placeholder="0.00" {...register('plannedMonthlyContribution')} />
      </Field>
      <div className="flex flex-wrap items-center justify-between gap-2 pt-2">
        {goal ? (
          confirmDelete ? (
            <div className="flex items-center gap-2" role="group" aria-label="Confirm remove">
              <Button
                type="button"
                variant="danger"
                size="sm"
                onClick={async () => {
                  try {
                    await api.goals.remove(goal.id);
                    await invalidate();
                    onDone();
                  } catch (e) {
                    setFormError(applyApiError(e));
                  }
                }}
              >
                Yes, remove
              </Button>
              <Button type="button" variant="ghost" size="sm" onClick={() => setConfirmDelete(false)}>Keep it</Button>
            </div>
          ) : (
            <Button type="button" variant="ghost" size="sm" onClick={() => setConfirmDelete(true)}>Remove goal</Button>
          )
        ) : (
          <span />
        )}
        <Button type="submit" loading={isSubmitting}>{goal ? 'Save goal' : 'Add goal'}</Button>
      </div>
      {confirmDelete && <p className="text-sm text-text-secondary">Your contribution history is kept.</p>}
    </form>
  );
}

export function ContributionForm({ goal, onDone }: { goal: SavingsGoal; onDone: () => void }) {
  const today = useToday();
  const invalidate = useInvalidateFinance();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<GoalContributionInput>({
    resolver: zodResolver(goalContributionSchema),
    defaultValues: { amount: goal.suggestedMonthly ?? goal.plannedMonthlyContribution ?? '', withdrawal: false, note: '' },
  });
  const { register, handleSubmit, setError, control, formState: { errors, isSubmitting } } = form;
  const withdrawal = useWatch({ control, name: 'withdrawal' });

  return (
    <form
      noValidate
      className="flex flex-col gap-4"
      onSubmit={handleSubmit(async (raw) => {
        setFormError(null);
        const v = goalContributionSchema.parse(raw);
        try {
          await api.goals.contribute(goal.id, {
            amount: v.withdrawal ? `-${v.amount}` : v.amount,
            contributedOn: today,
            note: v.note || null,
          });
          await invalidate();
          onDone();
        } catch (e) {
          setFormError(applyApiError(e, setError));
        }
      })}
    >
      {formError && <Alert tone="error">{formError}</Alert>}
      <p className="text-sm text-text-secondary">
        {money(goal.savedAmount, goal.currency)} saved of {money(goal.targetAmount, goal.currency)}.
        Record money you’ve moved to savings; this doesn’t move money for you.
      </p>
      <Field label="Amount" error={errors.amount?.message}>
        <Input inputMode="decimal" autoComplete="off" placeholder="0.00" {...register('amount')} />
      </Field>
      <Checkbox label="This is a withdrawal" hint="Took some back out? That’s fine. Record it so the total stays accurate." {...register('withdrawal')} />
      <Field label="Note (optional)" error={errors.note?.message}>
        <Input autoComplete="off" {...register('note')} />
      </Field>
      <Button type="submit" loading={isSubmitting}>{withdrawal ? 'Record withdrawal' : 'Add to goal'}</Button>
    </form>
  );
}
