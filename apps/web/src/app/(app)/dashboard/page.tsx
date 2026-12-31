'use client';

import { relativeDay, toCents, type BillOccurrence, type IncomeOccurrence } from '@pocketwise/types';
import { ArrowRight, CheckCircle2, Circle, Landmark, Receipt, Wallet } from 'lucide-react';
import Link from 'next/link';
import { useState } from 'react';
import { Amount } from '@/components/finance/amount';
import { AvailableToSpendCard } from '@/components/finance/available-to-spend';
import { CategoryLabel, useCategoryMap } from '@/components/finance/category-label';
import { PaymentDialog, type PaymentTarget } from '@/components/finance/payment-dialog';
import { BillStatusBadge, IncomeStatusBadge } from '@/components/finance/status-badge';
import { ForecastCard } from '@/components/plan/forecast-card';
import { VerifyEmailBanner } from '@/components/layout/verify-email-banner';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Card, CardHeader, CardTitle } from '@/components/ui/card';
import { Spinner } from '@/components/ui/spinner';
import { api } from '@/lib/api';
import { useAuth } from '@/lib/auth-context';
import { money, useLocale } from '@/lib/format';
import { useCategories, useDashboard } from '@/lib/queries';
import { greeting } from '@/lib/utils';

export default function DashboardPage() {
  const { user } = useAuth();
  const locale = useLocale();
  const { data, isLoading, error } = useDashboard();
  const { data: categories } = useCategories();
  const categoryMap = useCategoryMap(categories);
  const [paying, setPaying] = useState<PaymentTarget | null>(null);
  if (!user) return null;
  const firstName = user.displayName.split(' ')[0];

  const payBill = (o: BillOccurrence) =>
    setPaying({
      kind: 'bill',
      title: `Pay ${o.billName}`,
      description: 'Enter less for a partial payment.',
      defaultAmount: o.remainingAmount,
      accountId: o.accountId,
      submit: (v) => api.bills.pay(o.id, { amount: v.amount, paidOn: v.date, accountId: v.accountId, recordTransaction: v.recordTransaction }),
    });
  const receive = (o: IncomeOccurrence) =>
    setPaying({
      kind: 'income',
      title: `Confirm ${o.sourceName}`,
      description: 'Change the amount if it was different.',
      defaultAmount: o.expectedAmount,
      accountId: o.accountId,
      submit: (v) => api.income.receive(o.id, { amount: v.amount, receivedOn: v.date, accountId: v.accountId, recordTransaction: v.recordTransaction }),
    });

  return (
    <>
      <div className="mb-8">
        <h1 className="text-2xl sm:text-[1.75rem]">{greeting(user.timezone)}, {firstName}</h1>
        <p className="mt-1 text-sm text-text-secondary">Here&apos;s where things stand.</p>
      </div>
      {!user.emailVerified && <VerifyEmailBanner email={user.email} />}
      {error && <Alert tone="error">We couldn’t load your dashboard. Please refresh to try again.</Alert>}
      {isLoading && <Spinner label="Loading your dashboard" />}

      {data && (
        <div className="flex flex-col gap-10">
          {data.otherCurrenciesExcluded && (
            <Alert>Amounts in other currencies aren’t included in these totals (we don’t convert currencies yet).</Alert>
          )}
          <SetupChecklist setup={data.setup} />

          <div className="grid gap-6 lg:grid-cols-[3fr_2fr] lg:gap-10">
            <AvailableToSpendCard data={data} />
            <div className="grid grid-cols-2 content-start gap-6 border-t border-border pt-6 lg:grid-cols-1 lg:border-l lg:border-t-0 lg:pl-10 lg:pt-0">
              <div>
                <h2 className="text-sm font-medium text-text-secondary">In your accounts</h2>
                <p className="mt-1 text-xl font-semibold tabular-nums">{money(data.balances.total, data.currency)}</p>
                <p className="mt-1 text-sm text-text-secondary">
                  {data.balances.accountCount === 0 ? 'No accounts yet' : `Across ${data.balances.accountCount} account${data.balances.accountCount === 1 ? '' : 's'} · `}
                  <Link href="/accounts" className="text-primary underline underline-offset-4 hover:decoration-2">{data.balances.accountCount === 0 ? 'Add one' : 'View'}</Link>
                </p>
              </div>
              <div>
                <h2 className="text-sm font-medium text-text-secondary">Next payday</h2>
                {data.availableToSpend.nextPayday ? (
                  <>
                    <p className="mt-1 text-xl font-semibold">{relativeDay(data.availableToSpend.nextPayday.date, data.today, locale)}</p>
                    <p className="mt-1 text-sm text-text-secondary">
                      {data.availableToSpend.nextPayday.sourceName} · expected {money(data.availableToSpend.nextPayday.amount, data.currency)}
                    </p>
                  </>
                ) : (
                  <p className="mt-1 text-sm text-text-secondary">
                    No payday scheduled. <Link href="/income" className="text-primary underline underline-offset-4 hover:decoration-2">Add income</Link>
                  </p>
                )}
              </div>
            </div>
          </div>

          <Card flat>
            <CardHeader><CardTitle>This month</CardTitle></CardHeader>
            <dl className="grid gap-4 sm:grid-cols-3">
              <div>
                <dt className="text-sm text-text-secondary">Spent</dt>
                <dd className="text-xl font-semibold tabular-nums">{money(data.month.spent, data.currency)}</dd>
              </div>
              <div>
                <dt className="text-sm text-text-secondary">Income received</dt>
                <dd className="text-xl font-semibold tabular-nums">{money(data.month.incomeReceived, data.currency)}</dd>
                {data.month.incomeScheduled !== '0.00' && (
                  <dd className="text-sm text-text-secondary">of {money(data.month.incomeScheduled, data.currency)} scheduled</dd>
                )}
              </div>
              <div>
                <dt className="text-sm text-text-secondary">Bills paid</dt>
                <dd className="text-xl font-semibold tabular-nums">{money(data.month.billsPaid, data.currency)}</dd>
                {data.month.billsTotal !== '0.00' && (
                  <dd className="text-sm text-text-secondary">of {money(data.month.billsTotal, data.currency)} due this month</dd>
                )}
              </div>
            </dl>
            {data.spendingByCategory.length > 0 && (
              <SpendingBreakdown
                items={data.spendingByCategory}
                total={data.month.spent}
                currency={data.currency}
                label={(id) => <CategoryLabel category={id ? categoryMap.get(id) : null} />}
              />
            )}
          </Card>

          <ForecastCard />

          <div className="grid gap-10 lg:grid-cols-2">
            <Card flat>
              <CardHeader className="flex-row items-center justify-between">
                <CardTitle>Upcoming bills</CardTitle>
                <Link href="/bills" className="inline-flex min-h-6 items-center gap-1 text-sm text-text-secondary hover:text-text-primary pointer-coarse:min-h-11">All bills <ArrowRight className="h-3.5 w-3.5" aria-hidden /></Link>
              </CardHeader>
              {data.upcomingBills.length === 0 ? (
                <p className="text-sm text-text-secondary">Nothing due in the next two weeks.</p>
              ) : (
                <ul className="divide-y divide-border">
                  {data.upcomingBills.map((o) => (
                    <li key={o.id} className="flex items-center justify-between gap-3 py-2.5">
                      <div className="min-w-0">
                        <p className="truncate font-medium">{o.billName}</p>
                        <p className="flex flex-wrap items-center gap-x-2 text-sm text-text-secondary">
                          {relativeDay(o.dueDate, data.today, locale)} <BillStatusBadge status={o.status} />
                        </p>
                      </div>
                      <div className="flex items-center gap-2">
                        <Amount value={o.remainingAmount} currency={o.currency} className="font-medium" />
                        <Button size="sm" variant="outline" onClick={() => payBill(o)} aria-label={`Mark ${o.billName} paid`}>Paid</Button>
                      </div>
                    </li>
                  ))}
                </ul>
              )}
            </Card>
            <Card flat>
              <CardHeader className="flex-row items-center justify-between">
                <CardTitle>Expected income</CardTitle>
                <Link href="/income" className="inline-flex min-h-6 items-center gap-1 text-sm text-text-secondary hover:text-text-primary pointer-coarse:min-h-11">Income <ArrowRight className="h-3.5 w-3.5" aria-hidden /></Link>
              </CardHeader>
              {data.upcomingIncome.length === 0 ? (
                <p className="text-sm text-text-secondary">No paydays expected in the next 30 days.</p>
              ) : (
                <ul className="divide-y divide-border">
                  {data.upcomingIncome.map((o) => (
                    <li key={o.id} className="flex items-center justify-between gap-3 py-2.5">
                      <div className="min-w-0">
                        <p className="truncate font-medium">{o.sourceName}</p>
                        <p className="flex flex-wrap items-center gap-x-2 text-sm text-text-secondary">
                          {relativeDay(o.expectedDate, data.today, locale)} <IncomeStatusBadge status={o.status} late={o.late} />
                        </p>
                      </div>
                      <div className="flex items-center gap-2">
                        <Amount value={o.expectedAmount} currency={o.currency} className="text-text-secondary" />
                        {o.expectedDate <= data.today && (
                          <Button size="sm" variant="outline" onClick={() => receive(o)} aria-label={`Confirm ${o.sourceName} received`}>Received</Button>
                        )}
                      </div>
                    </li>
                  ))}
                </ul>
              )}
            </Card>
          </div>

          <Card flat>
            <CardHeader className="flex-row items-center justify-between">
              <CardTitle>Recent transactions</CardTitle>
              <Link href="/transactions" className="inline-flex min-h-6 items-center gap-1 text-sm text-text-secondary hover:text-text-primary pointer-coarse:min-h-11">All transactions <ArrowRight className="h-3.5 w-3.5" aria-hidden /></Link>
            </CardHeader>
            {data.recentTransactions.length === 0 ? (
              <p className="text-sm text-text-secondary">Nothing recorded yet. Use “Add expense” to record your first one.</p>
            ) : (
              <ul className="divide-y divide-border">
                {data.recentTransactions.map((t) => (
                  <li key={t.id} className="flex items-center justify-between gap-3 py-2.5">
                    <div className="min-w-0">
                      <p className="truncate font-medium">{t.description}</p>
                      <p className="text-sm text-text-secondary">{relativeDay(t.transactionDate, data.today, locale)}</p>
                    </div>
                    <Amount value={t.amount} currency={t.currency} direction={t.direction} className="font-medium" />
                  </li>
                ))}
              </ul>
            )}
          </Card>
        </div>
      )}
      <PaymentDialog target={paying} onClose={() => setPaying(null)} />
    </>
  );
}

function SetupChecklist({ setup }: { setup: { hasAccounts: boolean; hasIncomeSources: boolean; hasBills: boolean } }) {
  if (setup.hasAccounts && setup.hasIncomeSources && setup.hasBills) return null;
  const steps = [
    { done: setup.hasAccounts, href: '/accounts', icon: Landmark, title: 'Add an account', body: 'Today’s balance from your banking app.' },
    { done: setup.hasIncomeSources, href: '/income', icon: Wallet, title: 'Add your income', body: 'So we know when your next payday is.' },
    { done: setup.hasBills, href: '/bills', icon: Receipt, title: 'Add your bills', body: 'So they’re set aside before you spend.' },
  ];
  return (
    <Card flat>
      <CardHeader>
        <CardTitle>Finish setting up</CardTitle>
      </CardHeader>
      <ul className="grid gap-3 sm:grid-cols-3">
        {steps.map((s) => (
          <li key={s.href}>
            <Link href={s.href} className="flex h-full items-start gap-3 rounded-md border border-border p-3 hover:bg-background">
              {s.done ? <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-success" aria-hidden /> : <Circle className="mt-0.5 h-4 w-4 shrink-0 text-text-secondary" aria-hidden />}
              <span>
                <span className="block font-medium">{s.title}{s.done && <span className="sr-only"> (done)</span>}</span>
                <span className="block text-sm text-text-secondary">{s.body}</span>
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </Card>
  );
}

/** Accessible bar list (real text values; bars are decorative). */
function SpendingBreakdown({
  items,
  total,
  currency,
  label,
}: {
  items: { categoryId: string | null; amount: string }[];
  total: string;
  currency: string;
  label: (id: string | null) => React.ReactNode;
}) {
  const totalCents = toCents(total);
  const top = items.slice(0, 6);
  return (
    <div className="mt-6">
      <h3 className="mb-3 text-sm font-medium text-text-secondary">Where it went</h3>
      <ul className="flex flex-col gap-3">
        {top.map((i) => {
          const pct = totalCents > 0n ? Number((toCents(i.amount) * 1000n) / totalCents) / 10 : 0;
          return (
            <li key={i.categoryId ?? 'none'}>
              <div className="mb-1 flex items-center justify-between gap-2">
                {label(i.categoryId)}
                <span className="text-sm tabular-nums">{money(i.amount, currency)} <span className="text-text-secondary">({pct}%)</span></span>
              </div>
              <div className="h-1.5 overflow-hidden rounded-full bg-text-primary/[0.05]" aria-hidden>
                <div className="h-full rounded-full bg-secondary" style={{ width: `${Math.min(100, pct)}%` }} />
              </div>
            </li>
          );
        })}
      </ul>
    </div>
  );
}
