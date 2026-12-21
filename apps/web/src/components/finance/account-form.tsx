'use client';

import { zodResolver } from '@hookform/resolvers/zod';
import {
  ACCOUNT_TYPES,
  ACCOUNT_TYPE_LABELS,
  LIABILITY_ACCOUNT_TYPES,
  toCents,
  type Account,
  type AccountType,
} from '@pocketwise/types';
import { SUPPORTED_CURRENCIES, accountSchema, type AccountInput } from '@pocketwise/validation';
import { useState } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Select } from '@/components/ui/select';
import { api } from '@/lib/api';
import { useAuth } from '@/lib/auth-context';
import { applyApiError } from '@/lib/form-errors';
import { useInvalidateFinance } from '@/lib/queries';

const EVERYDAY: AccountType[] = ['CHEQUING', 'CASH'];
const isLiability = (t: AccountType) => LIABILITY_ACCOUNT_TYPES.includes(t);

/**
 * Create or edit a manual account. For credit cards and lines of credit people enter the amount
 * owed as a positive number; we store it as a negative balance.
 */
export function AccountForm({ account, onDone }: { account?: Account; onDone: (a: Account) => void }) {
  const { user } = useAuth();
  const invalidate = useInvalidateFinance();
  const [formError, setFormError] = useState<string | null>(null);
  /** Linked to a bank: the balance and type come from the bank. */
  const linked = !!account?.connectionId;
  const initialBalance = account
    ? account.liability
      ? account.currentBalance.replace(/^-/, '')
      : account.currentBalance
    : '';
  const { register, handleSubmit, control, setValue, setError, formState: { errors, isSubmitting } } = useForm<AccountInput>({
    resolver: zodResolver(accountSchema),
    defaultValues: {
      name: account?.name ?? '',
      type: account?.type ?? 'CHEQUING',
      currency: (account?.currency ?? user?.defaultCurrency ?? 'CAD') as AccountInput['currency'],
      institutionName: account?.institutionName ?? '',
      mask: account?.mask ?? '',
      currentBalance: initialBalance,
      includeInAvailable: account?.includeInAvailable ?? true,
    },
  });
  const type = useWatch({ control, name: 'type' }) as AccountType;

  return (
    <form
      noValidate
      className="flex flex-col gap-4"
      onSubmit={handleSubmit(async (raw) => {
        setFormError(null);
        const v = accountSchema.parse(raw);
        const signed = isLiability(v.type) && !v.currentBalance.startsWith('-') && v.currentBalance !== '0'
          ? `-${v.currentBalance}`
          : v.currentBalance;
        try {
          let saved: Account;
          if (account) {
            saved = await api.accounts.update(account.id, {
              name: v.name,
              type: v.type,
              institutionName: v.institutionName ?? '',
              mask: v.mask ?? '',
              includeInAvailable: v.includeInAvailable,
            });
            if (!linked && toCents(v.currentBalance) !== toCents(initialBalance || '0')) {
              saved = await api.accounts.setBalance(account.id, signed);
            }
          } else {
            saved = await api.accounts.create({
              name: v.name,
              type: v.type,
              currency: v.currency,
              institutionName: v.institutionName || undefined,
              mask: v.mask || undefined,
              currentBalance: signed,
              includeInAvailable: v.includeInAvailable,
            });
          }
          await invalidate();
          onDone(saved);
        } catch (e) {
          setFormError(applyApiError(e, setError));
        }
      })}
    >
      {formError && <Alert tone="error">{formError}</Alert>}
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Account name" error={errors.name?.message}>
          <Input autoComplete="off" placeholder="e.g. Everyday chequing" {...register('name')} />
        </Field>
        <Field label="Type" error={errors.type?.message}>
          <Select
            disabled={linked}
            {...register('type', {
              onChange: (e) => {
                if (!account) setValue('includeInAvailable', EVERYDAY.includes(e.target.value as AccountType));
              },
            })}
          >
            {ACCOUNT_TYPES.map((t) => (
              <option key={t} value={t}>
                {ACCOUNT_TYPE_LABELS[t]}
              </option>
            ))}
          </Select>
        </Field>
      </div>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field
          label={isLiability(type) ? 'Amount owed right now' : 'Current balance'}
          error={errors.currentBalance?.message}
          hint={
            linked
              ? 'Comes from your bank and updates each time it syncs.'
              : account
                ? 'Changing this restates the balance as of now.'
                : 'Check your banking app for today’s balance.'
          }
        >
          <Input inputMode="decimal" autoComplete="off" placeholder="0.00" disabled={linked} {...register('currentBalance')} />
        </Field>
        <Field label="Currency" error={errors.currency?.message} hint={account ? 'Can’t be changed after creating.' : undefined}>
          <Select disabled={!!account} {...register('currency')}>
            {SUPPORTED_CURRENCIES.map((c) => (
              <option key={c} value={c}>
                {c}
              </option>
            ))}
          </Select>
        </Field>
      </div>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Bank or institution (optional)" error={errors.institutionName?.message}>
          <Input autoComplete="off" {...register('institutionName')} />
        </Field>
        <Field label="Last 4 digits (optional)" error={errors.mask?.message} hint="Never enter a full account or card number.">
          <Input inputMode="numeric" autoComplete="off" maxLength={4} {...register('mask')} />
        </Field>
      </div>
      <Checkbox
        label="Count toward available to spend"
        hint="Usually your chequing and cash. Savings and credit cards are left out by default."
        {...register('includeInAvailable')}
      />
      <Button type="submit" loading={isSubmitting}>
        {account ? 'Save account' : 'Add account'}
      </Button>
    </form>
  );
}
