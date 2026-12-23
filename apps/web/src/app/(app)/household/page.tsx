'use client';

import { relativeDay, relativeDayInSentence, type HouseholdSummary } from '@pocketwise/types';
import Link from 'next/link';
import { Amount } from '@/components/finance/amount';
import { BillStatusBadge } from '@/components/finance/status-badge';
import { ContributionCalculator } from '@/components/household/contribution-calculator';
import { CreateHousehold, MembersCard, ReceivedInvitations } from '@/components/household/manage';
import { SettleUpCard } from '@/components/household/settle-up';
import { VerifyEmailBanner } from '@/components/layout/verify-email-banner';
import { ProgressBar } from '@/components/plans/progress-bar';
import { Alert } from '@/components/ui/alert';
import { Card, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { PageHeader } from '@/components/ui/page-header';
import { Spinner } from '@/components/ui/spinner';
import { useAuth } from '@/lib/auth-context';
import { money, useLocale } from '@/lib/format';
import { useHouseholdSummary, useMyHousehold } from '@/lib/queries';

export default function HouseholdPage() {
  const { user } = useAuth();
  const mine = useMyHousehold();
  const household = mine.data?.household ?? null;
  const summary = useHouseholdSummary(Boolean(household));

  return (
    <>
      <PageHeader
        title={household?.name ?? 'Household'}
        description="Shared bills, budgets and goals in one place. Private spending stays private."
      />
      {mine.error && <Alert tone="error">We couldn’t load your household. Please try again.</Alert>}
      {mine.isLoading && <Spinner label="Loading household" />}

      {mine.data && !household && (
        <div className="flex flex-col gap-6">
          {!mine.data.emailVerified && user && (
            <>
              <VerifyEmailBanner email={user.email} />
              <Alert>Verify your email to start a household or see invitations sent to you.</Alert>
            </>
          )}
          <ReceivedInvitations invitations={mine.data.invitations} inHousehold={false} />
          {mine.data.emailVerified && <CreateHousehold />}
        </div>
      )}

      {household && (
        <div className="flex flex-col gap-6">
          {summary.error && <Alert tone="error">We couldn’t load the household summary. Please try again.</Alert>}
          {summary.isLoading && <Spinner label="Loading household summary" />}
          {summary.data && <Overview s={summary.data} />}
          {user && <SettleUpCard me={user.id} />}
          {summary.data && (
            <ContributionCalculator
              members={summary.data.members}
              currency={summary.data.currency}
              sharedBillsMonthly={summary.data.sharedBillsMonthly}
            />
          )}
          <MembersCard household={household} />
          <ReceivedInvitations invitations={mine.data?.invitations ?? []} inHousehold />
        </div>
      )}
    </>
  );
}

function Overview({ s }: { s: HouseholdSummary }) {
  const locale = useLocale();
  const c = s.currency;
  return (
    <>
      {s.otherCurrenciesExcluded && <Alert>Shared amounts in other currencies aren’t included in these totals.</Alert>}
      <div className="grid gap-4 sm:grid-cols-3">
        <Stat label="Shared spending this month" value={money(s.sharedSpent, c)} />
        <Stat label="Shared bills, monthly average" value={money(s.sharedBillsMonthly, c)} />
        <Stat label="Shared bills paid this month" value={`${money(s.billsPaidThisMonth, c)} of ${money(s.billsThisMonth, c)}`} />
      </div>

      <Card>
        <CardHeader>
          <CardTitle>Members this month</CardTitle>
          <CardDescription>Only what each person chose to share is counted.</CardDescription>
        </CardHeader>
        <div className="-mx-6 overflow-x-auto">
          <table className="w-full text-sm">
            <thead>
              <tr className="text-left text-text-secondary">
                <th scope="col" className="px-6 py-2 font-medium">Member</th>
                <th scope="col" className="px-6 py-2 text-right font-medium">Shared spending</th>
                <th scope="col" className="px-6 py-2 text-right font-medium">Bills they pay (monthly)</th>
                <th scope="col" className="px-6 py-2 text-right font-medium">Shared income (monthly)</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border">
              {s.members.map((m) => (
                <tr key={m.userId}>
                  <th scope="row" className="px-6 py-2 text-left font-medium">{m.displayName}{m.me && ' (you)'}</th>
                  <td className="px-6 py-2 text-right tabular-nums">{money(m.sharedSpent, c)}</td>
                  <td className="px-6 py-2 text-right tabular-nums">{money(m.billsResponsibleMonthly, c)}</td>
                  <td className="px-6 py-2 text-right tabular-nums">{m.sharedIncomeMonthly ? money(m.sharedIncomeMonthly, c) : <span className="text-text-secondary">Not shared</span>}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </Card>

      <div className="grid gap-6 lg:grid-cols-2">
        <Card>
          <CardHeader>
            <CardTitle>Upcoming shared bills</CardTitle>
          </CardHeader>
          {s.upcomingBills.length === 0 ? (
            <p className="text-sm text-text-secondary">
              No shared bills coming up. Tick “Share this bill” on any bill to add it here. <Link href="/bills" className="text-primary underline underline-offset-4 hover:decoration-2">Go to bills</Link>
            </p>
          ) : (
            <ul className="-mx-6 divide-y divide-border">
              {s.upcomingBills.map((o) => {
                const who = s.members.find((m) => m.userId === o.responsibleUserId);
                return (
                  <li key={o.id} className="flex items-center justify-between gap-2 px-6 py-2">
                    <div>
                      <p className="flex flex-wrap items-center gap-2 font-medium">{o.billName} <BillStatusBadge status={o.status} /></p>
                      <p className="text-sm text-text-secondary">
                        Due {relativeDayInSentence(o.dueDate, s.today, locale)}{who && ` · ${who.me ? 'you pay' : `${who.displayName} pays`}`}
                      </p>
                    </div>
                    <Amount value={o.remainingAmount} currency={o.currency} className="font-semibold" />
                  </li>
                );
              })}
            </ul>
          )}
        </Card>

        <Card>
          <CardHeader>
            <CardTitle>Household budgets and goals</CardTitle>
          </CardHeader>
          {s.budgets.length === 0 && s.goals.length === 0 ? (
            <p className="text-sm text-text-secondary">
              None yet. Add one from <Link href="/budgets" className="text-primary underline underline-offset-4 hover:decoration-2">Budgets</Link> or <Link href="/savings" className="text-primary underline underline-offset-4 hover:decoration-2">Savings goals</Link> and choose the household.
            </p>
          ) : (
            <ul className="flex flex-col gap-4">
              {s.budgets.map((b) => (
                <li key={b.id} className="flex flex-col gap-1.5">
                  <p className="flex justify-between text-sm"><span className="font-medium">{b.categoryName ?? 'All shared spending'}</span><span className="tabular-nums">{money(b.spent, c)} of {money(b.amount, c)}</span></p>
                  <ProgressBar percent={b.percentUsed} label={`${b.categoryName ?? 'All shared spending'}: ${b.percentUsed}% used`} tone={b.state === 'OVER' ? 'over' : b.state === 'NEARING' ? 'nearing' : 'default'} />
                  <p className="text-sm text-text-secondary">{b.summary}</p>
                </li>
              ))}
              {s.goals.map((g) => (
                <li key={g.id} className="flex flex-col gap-1.5">
                  <p className="flex justify-between text-sm"><span className="font-medium">{g.name}</span><span className="tabular-nums">{money(g.savedAmount, c)} of {money(g.targetAmount, c)}</span></p>
                  <ProgressBar percent={g.percentComplete} label={`${g.name}: ${g.percentComplete}% saved`} />
                </li>
              ))}
            </ul>
          )}
        </Card>
      </div>

      {s.recentShared.length > 0 && (
        <Card>
          <CardHeader>
            <CardTitle>Recent shared spending</CardTitle>
            <CardDescription><Link href="/transactions" className="text-primary underline underline-offset-4 hover:decoration-2">See all shared transactions</Link></CardDescription>
          </CardHeader>
          <ul className="-mx-6 divide-y divide-border">
            {s.recentShared.map((t) => (
              <li key={t.id} className="flex items-center justify-between gap-2 px-6 py-2">
                <div>
                  <p className="font-medium">{t.description}</p>
                  <p className="text-sm text-text-secondary">{t.ownerName} · {relativeDay(t.transactionDate, s.today, locale)}{t.categoryName && ` · ${t.categoryName}`}</p>
                </div>
                <Amount value={t.amount} currency={t.currency} direction={t.direction} className="font-semibold" />
              </li>
            ))}
          </ul>
        </Card>
      )}
    </>
  );
}

function Stat({ label, value }: { label: string; value: string }) {
  return (
    <Card className="p-5">
      <h2 className="text-sm font-medium text-text-secondary">{label}</h2>
      <p className="mt-1 text-xl font-semibold tabular-nums">{value}</p>
    </Card>
  );
}
