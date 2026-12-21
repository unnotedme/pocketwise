'use client';

import { formatDate, type Dashboard } from '@pocketwise/types';
import { ChevronDown } from 'lucide-react';
import Link from 'next/link';
import { Card } from '@/components/ui/card';
import { useAuth } from '@/lib/auth-context';
import { money, useLocale } from '@/lib/format';
import { useAccounts } from '@/lib/queries';

/** The headline estimate, always paired with its arithmetic ("How is this calculated?"). */
export function AvailableToSpendCard({ data }: { data: Dashboard }) {
  const locale = useLocale();
  const { user } = useAuth();
  const { data: accounts } = useAccounts();
  const linked = (accounts ?? []).filter((x) => x.connectionId && x.includeInAvailable && !x.archived);
  const oldest = linked.map((x) => x.balanceStatedAt).sort()[0];
  const linkedSync = oldest
    ? new Date(oldest).toLocaleString(locale, {
        month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit', timeZone: user?.timezone ?? 'America/Halifax',
      })
    : null;
  const a = data.availableToSpend;
  const c = data.currency;
  const through = formatDate(a.billsThrough, locale, { weekday: 'short', month: 'short', day: 'numeric' });
  const until = a.basis === 'NEXT_PAYDAY' && a.nextPayday
    ? `until your next payday (${formatDate(a.nextPayday.date, locale, { month: 'short', day: 'numeric' })})`
    : 'until the end of the month';

  return (
    <Card className="flex flex-col gap-3">
      <div>
        <h2 className="text-sm font-medium text-text-secondary">Available to spend</h2>
        {a.amount === null ? (
          <>
            <p className="mt-1 text-lg font-semibold">Add an account to see this</p>
            <p className="mt-1 text-sm text-text-secondary">
              It starts from the balance of your everyday accounts.{' '}
              <Link href="/accounts" className="text-primary underline underline-offset-4 hover:decoration-2">Add an account</Link>
            </p>
          </>
        ) : (
          <>
            <p className="mt-1 text-3xl font-semibold tabular-nums sm:text-4xl">{money(a.amount, c)}</p>
            <p className="mt-1 text-sm text-text-secondary">Estimate {until}</p>
          </>
        )}
      </div>
      {a.amount !== null && (
        <details className="group rounded-md border border-border bg-background px-4 py-2 text-sm">
          <summary className="flex min-h-9 cursor-pointer list-none items-center justify-between font-medium [&::-webkit-details-marker]:hidden">
            How is this calculated?
            <ChevronDown className="h-4 w-4 transition-transform group-open:rotate-180 motion-reduce:transition-none" aria-hidden />
          </summary>
          <dl className="mt-2 grid grid-cols-[1fr_auto] gap-x-4 gap-y-1 pb-2">
            <dt>Balance of accounts you count</dt>
            <dd className="text-right tabular-nums">{money(a.includedBalance, c)}</dd>
            <dt>
              Unpaid bills due through {through} ({a.billCount})
              {a.overdueBills !== '0.00' && <span className="block text-text-secondary">includes {money(a.overdueBills, c)} past due</span>}
            </dt>
            <dd className="text-right tabular-nums">−{money(a.billsDue, c)}</dd>
            <dt>Planned savings <span className="text-text-secondary">(still to put toward your goals this month)</span></dt>
            <dd className="text-right tabular-nums">−{money(a.plannedSavings, c)}</dd>
            <dt className="border-t border-border pt-1 font-semibold">Available to spend</dt>
            <dd className="border-t border-border pt-1 text-right font-semibold tabular-nums">{money(a.amount, c)}</dd>
          </dl>
          <p className="pb-2 text-text-secondary">
            Expected income isn’t added until you confirm it arrived. Bills due on payday are assumed to come out of
            that pay. Only {c} amounts are included.
            {linkedSync && ` Balances from connected banks are as of their last sync (${linkedSync}).`}
          </p>
        </details>
      )}
    </Card>
  );
}
