'use client';

import { zodResolver } from '@hookform/resolvers/zod';
import type { Bill } from '@pocketwise/types';
import { billSchema, type BillInput } from '@pocketwise/validation';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Textarea } from '@/components/ui/textarea';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { useToday } from '@/lib/format';
import { useAccounts, useCategories, useInvalidateFinance } from '@/lib/queries';
import { AccountSelect, CategorySelect } from './pickers';
import { ScheduleFields, toSchedulePayload } from './schedule-fields';
import { useSyncSelectsWithOptions } from './use-default-account';

const BILL_FREQUENCIES = ['MONTHLY', 'WEEKLY', 'BIWEEKLY', 'TWICE_MONTHLY', 'QUARTERLY', 'ANNUALLY', 'ONCE'] as const;

export function BillForm({
  bill,
  onDone,
  submitLabel,
  compact = false,
}: {
  bill?: Bill;
  onDone: (b: Bill) => void;
  submitLabel?: string;
  /** Onboarding: hide the less common fields. */
  compact?: boolean;
}) {
  const today = useToday();
  const invalidate = useInvalidateFinance();
  const { data: accounts = [] } = useAccounts();
  const { data: categories = [] } = useCategories();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<BillInput>({
    resolver: zodResolver(billSchema),
    defaultValues: {
      name: bill?.name ?? '',
      amount: bill?.amount ?? '',
      categoryId: bill?.categoryId ?? '',
      accountId: bill?.accountId ?? '',
      schedule: {
        frequency: bill?.schedule.frequency ?? 'MONTHLY',
        startDate: bill?.nextDueDate ?? bill?.schedule.startDate ?? today,
        dayOfMonth: bill?.schedule.dayOfMonth ?? '',
        secondDayOfMonth: bill?.schedule.secondDayOfMonth ?? '',
        endDate: bill?.schedule.endDate ?? '',
      },
      autopay: bill?.autopay ?? false,
      reminderDaysBefore: bill?.reminderDaysBefore ?? 3,
      notes: bill?.notes ?? '',
    },
  });
  const { register, handleSubmit, watch, setError, reset, formState: { errors, isSubmitting } } = form;
  useSyncSelectsWithOptions(form, ['categoryId', 'accountId']);

  return (
    <form
      noValidate
      className="flex flex-col gap-4"
      onSubmit={handleSubmit(async (raw) => {
        setFormError(null);
        const v = billSchema.parse(raw);
        const body = {
          name: v.name,
          amount: v.amount,
          categoryId: v.categoryId ?? null,
          accountId: v.accountId ?? null,
          schedule: toSchedulePayload(v.schedule),
          autopay: v.autopay,
          reminderDaysBefore: v.reminderDaysBefore,
          notes: v.notes || null,
        };
        try {
          const saved = bill ? await api.bills.update(bill.id, body) : await api.bills.create(body);
          await invalidate();
          if (compact) reset();
          onDone(saved);
        } catch (e) {
          setFormError(applyApiError(e, setError));
        }
      })}
    >
      {formError && <Alert tone="error">{formError}</Alert>}
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Bill name" error={errors.name?.message}>
          <Input autoComplete="off" placeholder="e.g. Rent" {...register('name')} />
        </Field>
        <Field label="Amount" error={errors.amount?.message} hint={compact ? undefined : 'For bills that vary, use a typical amount and adjust each one.'}>
          <Input inputMode="decimal" autoComplete="off" placeholder="0.00" {...register('amount')} />
        </Field>
      </div>
      <ScheduleFields
        register={register}
        watch={watch}
        errors={errors.schedule}
        startLabel="Next due date"
        frequencies={BILL_FREQUENCIES}
      />
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Category" error={errors.categoryId?.message}>
          <CategorySelect categories={categories} kinds={['EXPENSE']} current={bill?.categoryId} {...register('categoryId')} />
        </Field>
        <Field label="Paid from (optional)" error={errors.accountId?.message}>
          <AccountSelect accounts={accounts} current={bill?.accountId} {...register('accountId')} />
        </Field>
      </div>
      {!compact && (
        <>
          <Checkbox
            label="Paid automatically (autopay)"
            hint="We’ll still ask you to confirm it went through, so your balance stays accurate."
            {...register('autopay')}
          />
          <Field label="Remind me this many days before" error={errors.reminderDaysBefore?.message} hint="Reminders start in a later release; we’ll use this setting.">
            <Input type="number" min={0} max={30} inputMode="numeric" {...register('reminderDaysBefore')} />
          </Field>
          <Field label="Notes (optional)" error={errors.notes?.message}>
            <Textarea {...register('notes')} />
          </Field>
        </>
      )}
      <Button type="submit" loading={isSubmitting}>
        {submitLabel ?? (bill ? 'Save bill' : 'Add bill')}
      </Button>
    </form>
  );
}
