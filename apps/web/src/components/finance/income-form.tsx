'use client';

import { zodResolver } from '@hookform/resolvers/zod';
import { INCOME_TYPES, INCOME_TYPE_LABELS, type IncomeSource, type Ownership } from '@pocketwise/types';
import { incomeSourceSchema, type IncomeSourceInput } from '@pocketwise/validation';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Select } from '@/components/ui/select';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { useToday } from '@/lib/format';
import { useAccounts, useCategories, useInvalidateFinance } from '@/lib/queries';
import { ShareCheckbox } from '@/components/household/share-fields';
import { AccountSelect, CategorySelect } from './pickers';
import { ScheduleFields, toSchedulePayload } from './schedule-fields';
import { useDefaultAccount, useSyncSelectsWithOptions } from './use-default-account';

const SALARY_CATEGORY = '00000000-0000-4000-8000-000000000201';

export function IncomeForm({
  source,
  onDone,
  submitLabel,
}: {
  source?: IncomeSource;
  onDone: (s: IncomeSource) => void;
  submitLabel?: string;
}) {
  const today = useToday();
  const invalidate = useInvalidateFinance();
  const { data: accounts = [] } = useAccounts();
  const { data: categories = [] } = useCategories();
  const [formError, setFormError] = useState<string | null>(null);
  const [ownership, setOwnership] = useState<Ownership>(source?.ownership ?? 'PRIVATE');
  const form = useForm<IncomeSourceInput>({
    resolver: zodResolver(incomeSourceSchema),
    defaultValues: {
      name: source?.name ?? '',
      type: source?.type ?? 'EMPLOYMENT',
      amount: source?.amount ?? '',
      amountBasis: source?.amountBasis ?? 'NET',
      accountId: source?.accountId ?? '',
      categoryId: source?.categoryId ?? SALARY_CATEGORY,
      schedule: {
        frequency: source?.schedule.frequency ?? 'BIWEEKLY',
        startDate: source?.nextExpectedDate ?? source?.schedule.startDate ?? today,
        dayOfMonth: source?.schedule.dayOfMonth ?? '',
        secondDayOfMonth: source?.schedule.secondDayOfMonth ?? '',
        endDate: source?.schedule.endDate ?? '',
      },
      notes: source?.notes ?? '',
    },
  });
  const { register, handleSubmit, watch, setError, formState: { errors, isSubmitting } } = form;
  useDefaultAccount(form, 'accountId', !source);
  useSyncSelectsWithOptions(form, ['categoryId', 'accountId']);

  return (
    <form
      noValidate
      className="flex flex-col gap-4"
      onSubmit={handleSubmit(async (raw) => {
        setFormError(null);
        const v = incomeSourceSchema.parse(raw);
        const body = {
          name: v.name,
          type: v.type,
          amount: v.amount,
          amountBasis: v.amountBasis,
          accountId: v.accountId ?? null,
          categoryId: v.categoryId ?? null,
          schedule: toSchedulePayload(v.schedule),
          active: source?.active ?? true,
          notes: v.notes || null,
          ownership,
        };
        try {
          const saved = source ? await api.income.update(source.id, body) : await api.income.create(body);
          await invalidate();
          onDone(saved);
        } catch (e) {
          setFormError(applyApiError(e, setError));
        }
      })}
    >
      {formError && <Alert tone="error">{formError}</Alert>}
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Name" error={errors.name?.message}>
          <Input autoComplete="off" placeholder="e.g. Paycheque" {...register('name')} />
        </Field>
        <Field label="Type" error={errors.type?.message}>
          <Select {...register('type')}>
            {INCOME_TYPES.map((t) => (
              <option key={t} value={t}>
                {INCOME_TYPE_LABELS[t]}
              </option>
            ))}
          </Select>
        </Field>
      </div>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Usual amount" error={errors.amount?.message}>
          <Input inputMode="decimal" autoComplete="off" placeholder="0.00" {...register('amount')} />
        </Field>
        <Field label="That amount is" error={errors.amountBasis?.message} hint="Take-home pay is what lands in your account.">
          <Select {...register('amountBasis')}>
            <option value="NET">Take-home (after deductions)</option>
            <option value="GROSS">Before deductions</option>
          </Select>
        </Field>
      </div>
      <ScheduleFields register={register} watch={watch} errors={errors.schedule} startLabel="Next payday" />
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Deposited into (optional)" error={errors.accountId?.message}>
          <AccountSelect accounts={accounts} current={source?.accountId} {...register('accountId')} />
        </Field>
        <Field label="Category" error={errors.categoryId?.message}>
          <CategorySelect categories={categories} kinds={['INCOME']} current={source?.categoryId} {...register('categoryId')} />
        </Field>
      </div>
      <ShareCheckbox
        ownership={ownership}
        onChange={setOwnership}
        noun="income source"
        hint="Lets your household split shared costs in proportion to income. Members see its name and amount, never your accounts or transactions."
      />
      <p className="text-sm text-text-secondary">
        Expected paydays are never counted as money you have. You confirm each one when it arrives.
      </p>
      <Button type="submit" loading={isSubmitting}>
        {submitLabel ?? (source ? 'Save income' : 'Add income')}
      </Button>
    </form>
  );
}
