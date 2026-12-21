'use client';

import { zodResolver } from '@hookform/resolvers/zod';
import { PAYMENT_METHODS, PAYMENT_METHOD_LABELS, type Ownership, type Transaction, type TransactionDirection } from '@pocketwise/types';
import { transactionSchema, type TransactionInput } from '@pocketwise/validation';
import { useState } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Segmented } from '@/components/ui/segmented';
import { Select } from '@/components/ui/select';
import { Textarea } from '@/components/ui/textarea';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { useToday } from '@/lib/format';
import { useAccounts, useCategories, useInvalidateFinance } from '@/lib/queries';
import { ShareCheckbox } from '@/components/household/share-fields';
import { AccountSelect, CategorySelect } from './pickers';
import { useDefaultAccount, useSyncSelectsWithOptions } from './use-default-account';

const DIRECTIONS = [
  { value: 'DEBIT', label: 'Expense' },
  { value: 'CREDIT', label: 'Income' },
  { value: 'TRANSFER', label: 'Transfer' },
] as const;

export function TransactionForm({
  transaction,
  onDone,
}: {
  transaction?: Transaction;
  onDone: () => void;
}) {
  const today = useToday();
  const invalidate = useInvalidateFinance();
  const { data: categories = [] } = useCategories();
  const { data: accounts = [] } = useAccounts();
  const [formError, setFormError] = useState<string | null>(null);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const linked = transaction?.link ?? null;
  const [ownership, setOwnership] = useState<Ownership>(transaction?.ownership ?? 'PRIVATE');

  const form = useForm<TransactionInput>({
    resolver: zodResolver(transactionSchema),
    defaultValues: {
      amount: transaction?.amount ?? '',
      description: transaction?.description ?? '',
      direction: transaction?.direction ?? 'DEBIT',
      transactionDate: transaction?.transactionDate ?? today,
      accountId: transaction?.accountId ?? '',
      transferAccountId: transaction?.transferAccountId ?? '',
      categoryId: transaction?.categoryId ?? '',
      paymentMethod: transaction?.paymentMethod ?? '',
      notes: transaction?.notes ?? '',
    },
  });
  const { register, handleSubmit, control, setValue, setError, formState } = form;
  const { errors, isSubmitting } = formState;
  useDefaultAccount(form, 'accountId', !transaction);
  /** From (or confirmed by) the bank: amount, date, direction and account follow the bank. */
  const bank = transaction?.fromBank ?? false;
  useSyncSelectsWithOptions(form, ['categoryId', 'accountId', 'transferAccountId']);
  const direction = (useWatch({ control, name: 'direction' }) ?? 'DEBIT') as TransactionDirection;

  return (
    <form
      noValidate
      className="flex flex-col gap-4"
      onSubmit={handleSubmit(async (raw) => {
        setFormError(null);
        const v = transactionSchema.parse(raw);
        const body = {
          amount: v.amount,
          description: v.description,
          direction: v.direction,
          transactionDate: v.transactionDate,
          accountId: v.accountId ?? null,
          transferAccountId: v.direction === 'TRANSFER' ? (v.transferAccountId ?? null) : null,
          categoryId: v.direction === 'TRANSFER' ? null : (v.categoryId ?? null),
          paymentMethod: v.direction === 'TRANSFER' ? null : (v.paymentMethod ?? null),
          notes: v.notes || null,
          ownership: v.direction === 'TRANSFER' ? 'PRIVATE' as const : ownership,
        };
        try {
          if (transaction) await api.transactions.update(transaction.id, body);
          else await api.transactions.create(body);
          await invalidate();
          onDone();
        } catch (e) {
          setFormError(applyApiError(e, setError));
        }
      })}
    >
      {formError && <Alert tone="error">{formError}</Alert>}
      {linked && (
        <Alert>
          Recorded from {linked.type === 'BILL_PAYMENT' ? 'a bill payment' : 'received income'} ({linked.name}). To change
          the amount, undo it on the {linked.type === 'BILL_PAYMENT' ? 'Bills' : 'Income'} page.
        </Alert>
      )}

      {bank && (
        <Alert>
          {transaction?.status === 'PENDING'
            ? 'Pending at your bank. The amount can still change when it posts. '
            : transaction?.bankMatched
              ? 'Confirmed by your bank. '
              : 'From your bank. '}
          The amount, date and account follow your bank; you can change the description, category, notes and sharing.
        </Alert>
      )}

      {!linked && !bank && (
        <Segmented
          legend="Type"
          value={direction}
          options={DIRECTIONS}
          onChange={(d) => setValue('direction', d, { shouldDirty: true })}
        />
      )}

      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Amount" error={errors.amount?.message}>
          <Input inputMode="decimal" autoComplete="off" placeholder="0.00" disabled={!!linked || bank} {...register('amount')} />
        </Field>
        <Field label="Date" error={errors.transactionDate?.message}>
          <Input type="date" disabled={bank} {...register('transactionDate')} />
        </Field>
      </div>

      <Field label="Description" error={errors.description?.message}>
        <Input autoComplete="off" placeholder={direction === 'CREDIT' ? 'e.g. Paycheque' : 'e.g. Groceries at the market'} {...register('description')} />
      </Field>

      {direction !== 'TRANSFER' && (
        <Field
          label="Category"
          error={errors.categoryId?.message}
          hint={direction === 'CREDIT' ? 'Choose a spending category to record a refund.' : undefined}
        >
          <CategorySelect
            categories={categories}
            kinds={direction === 'DEBIT' ? ['EXPENSE'] : ['INCOME', 'EXPENSE']}
            current={transaction?.categoryId}
            {...register('categoryId')}
          />
        </Field>
      )}

      <div className="grid gap-4 sm:grid-cols-2">
        <Field label={direction === 'TRANSFER' ? 'From account' : 'Account'} error={errors.accountId?.message}>
          <AccountSelect
            accounts={accounts}
            current={transaction?.accountId}
            emptyLabel={direction === 'TRANSFER' ? 'Choose an account' : 'No account'}
            disabled={bank}
            {...register('accountId')}
          />
        </Field>
        {direction === 'TRANSFER' ? (
          <Field label="To account" error={errors.transferAccountId?.message}>
            <AccountSelect accounts={accounts} current={transaction?.transferAccountId} emptyLabel="Choose an account" {...register('transferAccountId')} />
          </Field>
        ) : (
          <Field label="Paid with (optional)" error={errors.paymentMethod?.message}>
            <Select {...register('paymentMethod')}>
              <option value="">Not specified</option>
              {PAYMENT_METHODS.map((m) => (
                <option key={m} value={m}>
                  {PAYMENT_METHOD_LABELS[m]}
                </option>
              ))}
            </Select>
          </Field>
        )}
      </div>

      <Field label="Notes (optional)" error={errors.notes?.message}>
        <Textarea {...register('notes')} />
      </Field>

      {direction !== 'TRANSFER' && <ShareCheckbox ownership={ownership} onChange={setOwnership} noun="transaction" />}

      <div className="flex flex-wrap items-center justify-between gap-2 pt-2">
        {transaction ? (
          confirmDelete ? (
            <div className="flex items-center gap-2" role="group" aria-label="Confirm delete">
              <Button
                type="button"
                variant="danger"
                size="sm"
                onClick={async () => {
                  try {
                    await api.transactions.remove(transaction.id);
                    await invalidate();
                    onDone();
                  } catch (e) {
                    setFormError(applyApiError(e));
                  }
                }}
              >
                Yes, delete
              </Button>
              <Button type="button" variant="ghost" size="sm" onClick={() => setConfirmDelete(false)}>
                Keep it
              </Button>
            </div>
          ) : (
            <Button type="button" variant="ghost" size="sm" onClick={() => setConfirmDelete(true)}>
              Delete
            </Button>
          )
        ) : (
          <span />
        )}
        <Button type="submit" loading={isSubmitting}>
          {transaction ? 'Save changes' : 'Add transaction'}
        </Button>
      </div>
      {confirmDelete && linked && (
        <p className="text-sm text-text-secondary">
          Deleting this also undoes the {linked.type === 'BILL_PAYMENT' ? 'bill payment' : 'income confirmation'}.
        </p>
      )}
    </form>
  );
}
