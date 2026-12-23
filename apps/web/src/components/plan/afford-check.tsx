'use client';

import { formatDate, type AffordResult } from '@pocketwise/types';
import { useState, type FormEvent } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { money, useLocale, useToday } from '@/lib/format';
import { cn } from '@/lib/utils';

const HEADLINE: Record<AffordResult['verdict'], string> = {
  COMFORTABLE: 'Looks comfortable',
  TIGHT: 'Doable, but tight',
  ONLY_BY_PAUSING_SAVINGS: 'Possible if savings wait',
  SHORT: 'Not quite yet',
};

/** "Can I afford this?": calm, specific answers built from the forecast. Never a judgment. */
export function AffordCheck() {
  const today = useToday();
  const locale = useLocale();
  const [amount, setAmount] = useState('');
  const [date, setDate] = useState(today);
  const [description, setDescription] = useState('');
  const [everyday, setEveryday] = useState(true);
  const [result, setResult] = useState<AffordResult | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [fieldError, setFieldError] = useState<string | undefined>();
  const [busy, setBusy] = useState(false);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const clean = amount.replace(/[$,\s]/g, '');
    if (!/^\d+(\.\d{1,2})?$/.test(clean) || Number(clean) <= 0) {
      setFieldError('Enter an amount like 250 or 249.99.');
      return;
    }
    setFieldError(undefined);
    setError(null);
    setBusy(true);
    try {
      setResult(await api.forecast.afford({ amount: clean, date, description: description.trim() || null, includeEveryday: everyday }));
    } catch (err) {
      setResult(null);
      setError(applyApiError(err));
    } finally {
      setBusy(false);
    }
  };

  const d = (v: string) => formatDate(v, locale, { weekday: 'short', month: 'short', day: 'numeric' });

  return (
    <div className="flex flex-col gap-4">
      <form onSubmit={submit} noValidate className="grid gap-4 sm:grid-cols-2">
        <Field label="Amount" error={fieldError}>
          <Input inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} placeholder="0.00" autoComplete="off" />
        </Field>
        <Field label="When">
          <Input type="date" value={date} min={today} onChange={(e) => setDate(e.target.value || today)} />
        </Field>
        <div className="sm:col-span-2">
          <Field label="What is it? (optional)">
            <Input value={description} maxLength={80} onChange={(e) => setDescription(e.target.value)} placeholder="New winter tires" />
          </Field>
        </div>
        <div className="sm:col-span-2">
          <Checkbox label="Count my usual everyday spending" hint="Groceries, coffee and the like, estimated from the last 90 days." checked={everyday} onChange={(e) => setEveryday(e.target.checked)} />
        </div>
        <div><Button type="submit" loading={busy}>Check</Button></div>
      </form>

      <div aria-live="polite">
        {error && <Alert tone="error">{error}</Alert>}
        {result && <Verdict r={result} d={d} locale={locale} />}
      </div>
    </div>
  );
}

function Verdict({ r, d, locale }: { r: AffordResult; d: (v: string) => string; locale: string }) {
  const m = (v: string) => money(v, r.currency, locale);
  const what = r.description === 'This purchase' ? `${m(r.amount)}` : `${r.description} (${m(r.amount)})`;
  const good = r.verdict === 'COMFORTABLE';
  return (
    <div className={cn('rounded-lg border p-4', good ? 'border-success/30 bg-success/10' : 'border-primary-light bg-primary-light/50')}>
      <p className="text-lg font-semibold">{HEADLINE[r.verdict]}</p>
      <p className="mt-1">
        {r.verdict === 'COMFORTABLE' && <>After {what} on {d(r.date)}, your balance stays above a {m(r.cushion)} cushion. Its lowest point would be {m(r.lowestWith)} on {d(r.lowestWithDate)}.</>}
        {r.verdict === 'TIGHT' && <>After {what}, your balance stays above $0 but gets down to {m(r.lowestWith)} on {d(r.lowestWithDate)} — less than a {m(r.cushion)} cushion for surprises.</>}
        {r.verdict === 'ONLY_BY_PAUSING_SAVINGS' && <>{what} fits if your planned savings wait a little. With them, your balance would dip to {m(r.lowestWith)} on {d(r.lowestWithDate)}.</>}
        {r.verdict === 'SHORT' && <>Right now {what} would leave you about {m(r.shortfall ?? '0')} short{r.firstBelowZero ? ` around ${d(r.firstBelowZero)}` : ''}.</>}
      </p>
      {r.betterDate && <p className="mt-2">On {d(r.betterDate)}, after payday, it would fit comfortably.</p>}
      {r.availableToSpend && r.availableAfter && (
        <p className="mt-2 text-sm text-text-secondary">
          Your available to spend before payday would go from {m(r.availableToSpend)} to {m(r.availableAfter)}.
        </p>
      )}
      <p className="mt-2 text-sm text-text-secondary">
        Without it, your lowest point would be {m(r.lowestWithout)} on {d(r.lowestWithoutDate)}. This is an estimate from your bills, pay, savings plans
        {r.everydayPerDay ? ` and about ${m(r.everydayPerDay)} a day of everyday spending` : ''}.
      </p>
    </div>
  );
}
