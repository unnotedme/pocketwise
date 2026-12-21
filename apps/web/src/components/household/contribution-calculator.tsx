'use client';

import {
  SPLIT_METHOD_LABELS,
  SPLIT_METHODS,
  type AmountBasis,
  type ContributionResult,
  type HouseholdMemberSummary,
  type SplitMethod,
} from '@pocketwise/types';
import { useState } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Card, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Segmented } from '@/components/ui/segmented';
import { Select } from '@/components/ui/select';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { money } from '@/lib/format';

const clean = (v: string) => v.replace(/[$\s,%]/g, '');

/**
 * Works out who puts in how much toward shared costs. Nothing is saved: it's a calculator, and every
 * figure comes from the server with the arithmetic spelled out.
 */
export function ContributionCalculator({
  members,
  currency,
  sharedBillsMonthly,
}: {
  members: HouseholdMemberSummary[];
  currency: string;
  sharedBillsMonthly: string;
}) {
  const [method, setMethod] = useState<SplitMethod>('EQUAL');
  const [total, setTotal] = useState('');
  const [basis, setBasis] = useState<AmountBasis>('NET');
  const [values, setValues] = useState<Record<string, string>>({});
  const [result, setResult] = useState<ContributionResult | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const perMember = method === 'PERCENT' || method === 'FIXED';

  const calculate = async () => {
    setError(null);
    setBusy(true);
    try {
      setResult(
        await api.household.contributions({
          method,
          total: method === 'FIXED' || !clean(total) ? undefined : clean(total),
          basis: method === 'INCOME' ? basis : undefined,
          shares: perMember ? members.map((m) => ({ userId: m.userId, value: clean(values[m.userId] ?? '') || '0' })) : undefined,
        }),
      );
    } catch (e) {
      setResult(null);
      setError(applyApiError(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card>
      <CardHeader>
        <CardTitle>Who puts in what</CardTitle>
        <CardDescription>
          Try different ways to split shared costs. Nothing is saved or charged; it’s a calculator to help you
          agree.
        </CardDescription>
      </CardHeader>
      <form
        noValidate
        className="flex flex-col gap-4"
        onSubmit={(e) => {
          e.preventDefault();
          void calculate();
        }}
      >
        <Segmented
          legend="Split"
          value={method}
          options={SPLIT_METHODS.map((m) => ({ value: m, label: SPLIT_METHOD_LABELS[m] }))}
          onChange={(m) => {
            setMethod(m);
            setResult(null);
          }}
        />
        <div className="grid gap-4 sm:grid-cols-2">
          {method !== 'FIXED' && (
            <Field label="Monthly total to split" hint={`Leave blank to use your shared bills: ${money(sharedBillsMonthly, currency)} a month.`}>
              <Input inputMode="decimal" autoComplete="off" placeholder={sharedBillsMonthly} value={total} onChange={(e) => setTotal(e.target.value)} />
            </Field>
          )}
          {method === 'INCOME' && (
            <Field label="Compare incomes" hint="Uses income sources members have shared.">
              <Select value={basis} onChange={(e) => setBasis(e.target.value as AmountBasis)}>
                <option value="NET">Take-home pay</option>
                <option value="GROSS">Before deductions</option>
              </Select>
            </Field>
          )}
        </div>
        {perMember && (
          <fieldset className="grid gap-4 sm:grid-cols-2">
            <legend className="mb-2 text-sm font-medium">{method === 'PERCENT' ? 'Each person’s share (%)' : 'Each person’s amount'}</legend>
            {members.map((m) => (
              <Field key={m.userId} label={m.me ? `${m.displayName} (you)` : m.displayName}>
                <Input
                  inputMode="decimal"
                  autoComplete="off"
                  placeholder={method === 'PERCENT' ? '50' : '0.00'}
                  value={values[m.userId] ?? ''}
                  onChange={(e) => setValues({ ...values, [m.userId]: e.target.value })}
                />
              </Field>
            ))}
          </fieldset>
        )}
        <div>
          <Button type="submit" loading={busy}>Calculate</Button>
        </div>
      </form>
      {error && <Alert tone="error" className="mt-4">{error}</Alert>}
      {result && (
        <div className="mt-6 flex flex-col gap-4" aria-live="polite">
          <p className="text-sm text-text-secondary">
            {money(result.total, result.currency)} a month · {result.totalSource}
          </p>
          <ul className="grid gap-3 sm:grid-cols-2">
            {result.members.map((m) => (
              <li key={m.userId} className="rounded-md border border-border p-4">
                <p className="text-sm text-text-secondary">{m.displayName}</p>
                <p className="text-2xl font-semibold tabular-nums">{money(m.amount, result.currency)}</p>
                <p className="text-sm">{m.percent}% · {m.explanation}</p>
              </li>
            ))}
          </ul>
          <details>
            <summary className="cursor-pointer text-sm font-medium">Show the arithmetic</summary>
            <ol className="mt-2 list-decimal space-y-1 pl-5 text-sm">
              {result.steps.map((s, i) => <li key={i}>{s}</li>)}
            </ol>
          </details>
          {result.notes.map((n, i) => <p key={i} className="text-sm text-text-secondary">{n}</p>)}
        </div>
      )}
    </Card>
  );
}
