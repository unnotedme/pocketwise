'use client';

import { zodResolver } from '@hookform/resolvers/zod';
import type { Budget, PlanScope } from '@pocketwise/types';
import { budgetSchema, type BudgetInput } from '@pocketwise/validation';
import { useState } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { CategorySelect } from '@/components/finance/pickers';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Segmented } from '@/components/ui/segmented';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { useCategories, useInvalidateFinance, useMyHousehold } from '@/lib/queries';

export function BudgetForm({ budget, onDone }: { budget?: Budget; onDone: () => void }) {
  const invalidate = useInvalidateFinance();
  const { data: categories = [] } = useCategories();
  const household = useMyHousehold().data?.household ?? null;
  const [formError, setFormError] = useState<string | null>(null);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const form = useForm<BudgetInput>({
    resolver: zodResolver(budgetSchema),
    defaultValues: {
      scope: budget?.scope ?? 'PERSONAL',
      categoryId: budget?.categoryId ?? '',
      amount: budget?.amount ?? '',
      warnAtPercent: budget?.warnAtPercent ?? 80,
    },
  });
  const { register, handleSubmit, setValue, control, setError, formState: { errors, isSubmitting } } = form;
  const scope = (useWatch({ control, name: 'scope' }) ?? 'PERSONAL') as PlanScope;
  // Household budgets track the default categories every member shares.
  const choices = scope === 'HOUSEHOLD' ? categories.filter((c) => c.system) : categories;

  return (
    <form
      noValidate
      className="flex flex-col gap-4"
      onSubmit={handleSubmit(async (raw) => {
        setFormError(null);
        const v = budgetSchema.parse(raw);
        const body = { scope: v.scope, categoryId: v.categoryId ?? null, amount: v.amount, warnAtPercent: v.warnAtPercent };
        try {
          if (budget) await api.budgets.update(budget.id, body);
          else await api.budgets.create(body);
          await invalidate();
          onDone();
        } catch (e) {
          setFormError(applyApiError(e, setError));
        }
      })}
    >
      {formError && <Alert tone="error">{formError}</Alert>}
      {!budget && household && (
        <Segmented
          legend="Whose budget"
          value={scope}
          options={[
            { value: 'PERSONAL', label: 'Just mine' },
            { value: 'HOUSEHOLD', label: household.name },
          ]}
          onChange={(v) => setValue('scope', v, { shouldDirty: true })}
        />
      )}
      <Field
        label="Category"
        error={errors.categoryId?.message}
        hint={scope === 'HOUSEHOLD' ? 'Counts every member’s shared spending in this category.' : 'Leave as “All spending” for an overall monthly budget.'}
      >
        <CategorySelect categories={choices} kinds={['EXPENSE']} emptyLabel="All spending" current={budget?.categoryId} {...register('categoryId')} />
      </Field>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Monthly amount" error={errors.amount?.message}>
          <Input inputMode="decimal" autoComplete="off" placeholder="0.00" {...register('amount')} />
        </Field>
        <Field label="Let me know at (%)" error={errors.warnAtPercent?.message} hint="We’ll mark it as getting close.">
          <Input type="number" min={1} max={100} inputMode="numeric" {...register('warnAtPercent')} />
        </Field>
      </div>
      <div className="flex flex-wrap items-center justify-between gap-2 pt-2">
        {budget ? (
          confirmDelete ? (
            <div className="flex items-center gap-2" role="group" aria-label="Confirm remove">
              <Button
                type="button"
                variant="danger"
                size="sm"
                onClick={async () => {
                  try {
                    await api.budgets.remove(budget.id);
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
            <Button type="button" variant="ghost" size="sm" onClick={() => setConfirmDelete(true)}>Remove budget</Button>
          )
        ) : (
          <span />
        )}
        <Button type="submit" loading={isSubmitting}>{budget ? 'Save budget' : 'Add budget'}</Button>
      </div>
    </form>
  );
}
