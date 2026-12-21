'use client';

import { monthLabel, previousMonth } from '@pocketwise/types';
import { useQuery } from '@tanstack/react-query';
import { BarChart3 } from 'lucide-react';
import Link from 'next/link';
import { useState } from 'react';
import { CategoryBreakdown, IncomeSpendingChart, TrendChart } from '@/components/reports/charts';
import { Alert } from '@/components/ui/alert';
import { Card } from '@/components/ui/card';
import { EmptyState } from '@/components/ui/empty-state';
import { PageHeader } from '@/components/ui/page-header';
import { Select } from '@/components/ui/select';
import { Spinner } from '@/components/ui/spinner';
import { Field } from '@/components/ui/field';
import { api } from '@/lib/api';
import { money, useLocale, useToday } from '@/lib/format';
import { financeKeys } from '@/lib/queries';

const RANGES = [3, 6, 12] as const;

function Stat({ label, value, hint }: { label: string; value: string; hint?: string }) {
  return (
    <div className="flex flex-col gap-1 rounded-md border border-border bg-surface p-4">
      <span className="text-sm text-text-secondary">{label}</span>
      <span className="text-xl font-semibold tabular-nums">{value}</span>
      {hint && <span className="text-xs text-text-secondary">{hint}</span>}
    </div>
  );
}

export default function ReportsPage() {
  const locale = useLocale();
  const thisMonth = useToday().slice(0, 7);
  const [months, setMonths] = useState<number>(6);
  const [month, setMonth] = useState<string>(thisMonth);
  const { data, isLoading, isError } = useQuery({
    queryKey: [...financeKeys.all, 'reports', month, months],
    queryFn: () => api.reports({ month, months }),
  });
  const monthChoices = Array.from({ length: 12 }, (_, i) => {
    let m = thisMonth;
    for (let k = 0; k < i; k++) m = previousMonth(m);
    return m;
  });

  return (
    <>
      <PageHeader title="Reports" description="Where your money came from and where it went, month by month." />
      <div className="mb-6 flex flex-wrap gap-4">
        <div className="w-60">
          <Field label="Month">
            <Select value={month} onChange={(e) => setMonth(e.target.value)}>
              {monthChoices.map((m) => (
                <option key={m} value={m}>{monthLabel(m, locale, true)}{m === thisMonth ? ' (this month)' : ''}</option>
              ))}
            </Select>
          </Field>
        </div>
        <div className="w-60">
          <Field label="Compare over">
            <Select value={String(months)} onChange={(e) => setMonths(Number(e.target.value))}>
              {RANGES.map((r) => <option key={r} value={r}>{r} months</option>)}
            </Select>
          </Field>
        </div>
      </div>

      {isLoading && <Spinner label="Loading reports" />}
      {isError && <Alert tone="error">Reports couldn’t be loaded. Please try again in a moment.</Alert>}
      {data && !data.hasData && (
        <EmptyState
          icon={BarChart3}
          title="Nothing to report yet"
          description={<>Reports fill in as you add transactions. <Link className="text-primary underline" href="/transactions">Add one</Link> or connect a bank on the Accounts page.</>}
        />
      )}
      {data && data.hasData && (
        <div className="flex flex-col gap-6">
          {data.otherCurrenciesExcluded && (
            <Alert>These reports are in {data.currency}. Activity in other currencies isn’t included.</Alert>
          )}
          <Card><IncomeSpendingChart months={data.months} currency={data.currency} locale={locale} /></Card>
          <div className="grid gap-6 lg:grid-cols-2">
            <Card>
              {data.categories.length > 0 ? (
                <CategoryBreakdown categories={data.categories} currency={data.currency} locale={locale}
                  monthName={monthLabel(data.month, locale, true)} />
              ) : (
                <p className="text-sm text-text-secondary">No spending recorded in {monthLabel(data.month, locale, true)}.</p>
              )}
            </Card>
            <Card>
              <section aria-labelledby="ownership-title" className="flex flex-col gap-3">
                <h2 id="ownership-title" className="font-semibold">Personal and shared, {monthLabel(data.month, locale, true)}</h2>
                <p className="text-sm text-text-secondary">What you spent on your own versus for your household.</p>
                <div className="grid gap-3 sm:grid-cols-2">
                  <Stat label="Just you" value={money(data.ownership.yourPrivate, data.currency, locale)} hint="Private: only you see these" />
                  <Stat label="Your shared spending" value={money(data.ownership.yourShared, data.currency, locale)} />
                  {data.ownership.householdShared !== null && (
                    <Stat label={`${data.ownership.householdName ?? 'Household'}: everyone’s shared spending`}
                      value={money(data.ownership.householdShared, data.currency, locale)}
                      hint="Includes other members’ shared spending, never their private spending" />
                  )}
                </div>
              </section>
            </Card>
          </div>
          {data.trends.length > 0 && data.months.length > 1 && (
            <Card><TrendChart trends={data.trends} months={data.months} currency={data.currency} locale={locale} /></Card>
          )}
        </div>
      )}
    </>
  );
}
