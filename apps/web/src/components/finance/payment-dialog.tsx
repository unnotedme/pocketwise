'use client';

import { zodResolver } from '@hookform/resolvers/zod';
import { paymentSchema, type PaymentInput } from '@pocketwise/validation';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import { Dialog, DialogContent } from '@/components/ui/dialog';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { applyApiError } from '@/lib/form-errors';
import { useToday } from '@/lib/format';
import { useAccounts, useInvalidateFinance } from '@/lib/queries';
import { AccountSelect } from './pickers';
import { useDefaultAccount } from './use-default-account';

export interface PaymentTarget {
  title: string;
  description: string;
  defaultAmount: string;
  accountId: string | null;
  kind: 'bill' | 'income';
  submit: (v: { amount: string; date: string; accountId: string | null; recordTransaction: boolean }) => Promise<unknown>;
}

/** Shared "mark paid" / "mark received" dialog. Records a matching transaction unless unticked. */
export function PaymentDialog({ target, onClose }: { target: PaymentTarget | null; onClose: () => void }) {
  return (
    <Dialog open={target !== null} onOpenChange={(o) => !o && onClose()}>
      {target && (
        <DialogContent title={target.title} description={target.description}>
          <PaymentForm target={target} onDone={onClose} />
        </DialogContent>
      )}
    </Dialog>
  );
}

function PaymentForm({ target, onDone }: { target: PaymentTarget; onDone: () => void }) {
  const today = useToday();
  const invalidate = useInvalidateFinance();
  const { data: accounts = [] } = useAccounts();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<PaymentInput>({
    resolver: zodResolver(paymentSchema),
    defaultValues: { amount: target.defaultAmount, date: today, accountId: target.accountId ?? '', recordTransaction: true },
  });
  const { register, handleSubmit, setError, formState: { errors, isSubmitting } } = form;
  // With no account on the bill/income, default to the everyday account so the money actually moves.
  useDefaultAccount(form, 'accountId');
  const isBill = target.kind === 'bill';

  return (
    <form
      noValidate
      className="flex flex-col gap-4"
      onSubmit={handleSubmit(async (raw) => {
        setFormError(null);
        const v = paymentSchema.parse(raw);
        try {
          await target.submit({ amount: v.amount, date: v.date, accountId: v.accountId ?? null, recordTransaction: v.recordTransaction });
          await invalidate();
          onDone();
        } catch (e) {
          setFormError(applyApiError(e, setError));
        }
      })}
    >
      {formError && <Alert tone="error">{formError}</Alert>}
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label={isBill ? 'Amount paid' : 'Amount received'} error={errors.amount?.message}>
          <Input inputMode="decimal" autoComplete="off" {...register('amount')} />
        </Field>
        <Field label={isBill ? 'Paid on' : 'Received on'} error={errors.date?.message}>
          <Input type="date" max={today} {...register('date')} />
        </Field>
      </div>
      <Field label={isBill ? 'Paid from' : 'Deposited into'} error={errors.accountId?.message}>
        <AccountSelect accounts={accounts} {...register('accountId')} />
      </Field>
      <Checkbox
        label={isBill ? 'Also record this as an expense' : 'Also record this as income'}
        hint="Untick if you already added this transaction yourself, so it isn’t counted twice."
        {...register('recordTransaction')}
      />
      <Button type="submit" loading={isSubmitting}>
        {isBill ? 'Record payment' : 'Confirm received'}
      </Button>
    </form>
  );
}
