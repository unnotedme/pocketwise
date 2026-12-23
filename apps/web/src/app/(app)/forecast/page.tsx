'use client';

import { formatDate, relativeDayInSentence, type ForecastEvent } from '@pocketwise/types';
import { TrendingUp } from 'lucide-react';
import Link from 'next/link';
import { useState } from 'react';
import { AffordCheck } from '@/components/plan/afford-check';
import { ForecastChart } from '@/components/plan/forecast-chart';
import { Alert } from '@/components/ui/alert';
import { Card, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Checkbox } from '@/components/ui/checkbox';
import { EmptyState } from '@/components/ui/empty-state';
import { PageHeader } from '@/components/ui/page-header';
import { Segmented } from '@/components/ui/segmented';
import { Spinner } from '@/components/ui/spinner';
import { money, useLocale, useToday } from '@/lib/format';
import { useForecast } from '@/lib/queries';

const KIND: Record<ForecastEvent['type'], string> = {
  BILL: 'Bill',
  INCOME: 'Pay',
  SAVINGS: 'Savings',
  LIKELY_BILL: 'Likely charge',
  PURCHASE: 'Purchase',
};

export default function ForecastPage() {
  const today = useToday();
  const locale = useLocale();
  const [days, setDays] = useState<'30' | '60' | '90'>('60');
  const [everyday, setEveryday] = useState(true);
  const forecast = useForecast(Number(days), everyday);
  const f = forecast.data;
  const m = (v: string) => money(v, f?.currency ?? 'CAD', locale);
  const upcoming = (f?.days ?? []).filter((d) => d.events.length > 0).slice(0, 12);

  return (
    <>
      <PageHeader
        title="Plan ahead"
        description="Where your balance is heading, based on your bills, paydays and savings plans — and whether a purchase fits."
      />
      {forecast.error && <Alert tone="error" className="mb-4">We couldn’t work out your forecast. Please try again.</Alert>}
      {forecast.isLoading && <Spinner label="Working out your forecast" />}
      {f && !f.available && (
        <EmptyState
          icon={TrendingUp}
          title="Add an account to see your forecast"
          description="The forecast starts from the balances of accounts that count toward available to spend."
          action={<Link href="/accounts" className="text-primary underline underline-offset-4">Go to accounts</Link>}
        />
      )}
      {f?.available && (
        <div className="grid gap-6 xl:grid-cols-[minmax(0,1.6fr)_minmax(0,1fr)]">
          <div className="flex min-w-0 flex-col gap-6">
            <dl className="grid gap-4 sm:grid-cols-3">
              <Card className="p-4">
                <dt className="text-sm text-text-secondary">Balance now</dt>
                <dd className="text-2xl font-semibold tabular-nums">{m(f.startingBalance ?? '0')}</dd>
                <dd className="text-sm text-text-secondary">{f.accountCount} account{f.accountCount === 1 ? '' : 's'}</dd>
              </Card>
              <Card className="p-4">
                <dt className="text-sm text-text-secondary">Lowest before payday</dt>
                {f.lowestBeforePayday && f.lowestBeforePaydayDate ? (
                  <>
                    <dd className="text-2xl font-semibold tabular-nums">{m(f.lowestBeforePayday)}</dd>
                    <dd className="text-sm text-text-secondary">{relativeDayInSentence(f.lowestBeforePaydayDate, today, locale)}, payday {relativeDayInSentence(f.nextPayday!, today, locale)}</dd>
                  </>
                ) : (
                  <dd className="text-sm">No payday scheduled. <Link href="/income" className="text-primary underline underline-offset-4">Add income</Link></dd>
                )}
              </Card>
              <Card className="p-4">
                <dt className="text-sm text-text-secondary">Lowest in {Number(days)} days</dt>
                <dd className="text-2xl font-semibold tabular-nums">{m(f.lowestBalance ?? '0')}</dd>
                {f.lowestDate && <dd className="text-sm text-text-secondary">{relativeDayInSentence(f.lowestDate, today, locale)}</dd>}
              </Card>
            </dl>

            {f.firstBelowZero && (
              <Alert>
                Heads up: at this pace your balance could go below $0 around {formatDate(f.firstBelowZero, locale, { weekday: 'long', month: 'long', day: 'numeric' })}.
                Moving a bill’s date, pausing a savings contribution or a lighter week of spending before then would help.
              </Alert>
            )}

            <Card>
              <div className="mb-4 flex flex-wrap items-end justify-between gap-4">
                <Segmented legend="Look ahead" value={days} onChange={setDays}
                  options={[{ value: '30', label: '30 days' }, { value: '60', label: '60 days' }, { value: '90', label: '90 days' }]} />
                <Checkbox
                  label="Include everyday spending"
                  hint={f.everydayPerDay ? `About ${m(f.everydayPerDay)} a day, from your last 90 days.` : everyday ? 'Needs two weeks of history first.' : undefined}
                  checked={everyday}
                  onChange={(e) => setEveryday(e.target.checked)}
                />
              </div>
              <ForecastChart forecast={f} locale={locale} />
            </Card>

            {upcoming.length > 0 && (
              <Card>
                <CardHeader>
                  <CardTitle>What’s coming up</CardTitle>
                  <CardDescription>“Likely charges” repeat in your spending but aren’t set up as bills. <Link href="/bills" className="text-primary underline underline-offset-4">Review them on Bills</Link>.</CardDescription>
                </CardHeader>
                <ul className="-mx-6 divide-y divide-border">
                  {upcoming.map((d) => (
                    <li key={d.date} className="px-6 py-3">
                      <p className="text-sm font-medium">{formatDate(d.date, locale, { weekday: 'short', month: 'short', day: 'numeric' })}</p>
                      <ul className="mt-1 flex flex-col gap-1">
                        {d.events.map((e, i) => (
                          <li key={i} className="flex items-center justify-between gap-2 text-sm">
                            <span className="min-w-0 truncate">
                              <span className="text-text-secondary">{KIND[e.type]}{e.overdue ? ' (overdue)' : ''} · </span>{e.label}
                            </span>
                            <span className={`tabular-nums ${Number(e.amount) > 0 ? 'text-success' : ''}`}>{Number(e.amount) > 0 ? '+' : ''}{m(e.amount)}</span>
                          </li>
                        ))}
                      </ul>
                    </li>
                  ))}
                </ul>
              </Card>
            )}
          </div>

          <div className="flex flex-col gap-6">
            <Card className="self-start">
              <CardHeader>
                <CardTitle id="afford">Can I afford this?</CardTitle>
                <CardDescription>See how a purchase changes the weeks ahead before you make it.</CardDescription>
              </CardHeader>
              <AffordCheck />
            </Card>
            <Card className="self-start">
              <CardHeader><CardTitle>How this is worked out</CardTitle></CardHeader>
              <ul className="flex list-disc flex-col gap-2 pl-5 text-sm text-text-secondary">
                <li>It starts from the accounts that count toward available to spend.</li>
                <li>Unpaid bills you pay come out on their due dates; overdue ones count today.</li>
                <li>Expected pay arrives on your paydays, and planned savings come out at the start of each month.</li>
                <li>It’s an estimate from what Pocketwise knows — not a promise, and not financial advice.</li>
              </ul>
            </Card>
          </div>
        </div>
      )}
    </>
  );
}
