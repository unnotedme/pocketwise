'use client';

import {
  addMonths,
  formatDate,
  monthGrid,
  startOfMonth,
  type BillOccurrence,
  type CalendarRange,
  type IncomeOccurrence,
} from '@pocketwise/types';
import { ChevronLeft, ChevronRight } from 'lucide-react';
import { useMemo, useState } from 'react';
import { Amount } from '@/components/finance/amount';
import { BillStatusBadge, IncomeStatusBadge } from '@/components/finance/status-badge';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { PageHeader } from '@/components/ui/page-header';
import { Spinner } from '@/components/ui/spinner';
import { money, useLocale, useToday } from '@/lib/format';
import { useCalendar } from '@/lib/queries';
import { cn } from '@/lib/utils';

const WEEKDAYS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
const WEEKDAYS_LONG = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];

interface DayInfo {
  bills: BillOccurrence[];
  income: IncomeOccurrence[];
  spent?: string;
}

function indexByDay(data: CalendarRange | undefined): Map<string, DayInfo> {
  const map = new Map<string, DayInfo>();
  const get = (d: string) => map.get(d) ?? (map.set(d, { bills: [], income: [] }), map.get(d)!);
  data?.bills.forEach((b) => get(b.dueDate).bills.push(b));
  data?.income.forEach((i) => get(i.expectedDate).income.push(i));
  data?.days.forEach((d) => {
    if (d.spent !== '0.00') get(d.date).spent = d.spent;
  });
  return map;
}

export default function CalendarPage() {
  const today = useToday();
  const locale = useLocale();
  const [month, setMonth] = useState(startOfMonth(today));
  const [selected, setSelected] = useState(today);
  const weeks = useMemo(() => monthGrid(month), [month]);
  const from = weeks[0]![0]!;
  const to = weeks.at(-1)![6]!;
  const { data, isLoading, error } = useCalendar(from, to);
  const byDay = useMemo(() => indexByDay(data), [data]);
  const currency = data?.currency ?? 'CAD';
  const sel = byDay.get(selected);

  const go = (delta: number) => {
    const next = addMonths(month, delta);
    setMonth(next);
    setSelected(startOfMonth(next) === startOfMonth(today) ? today : next);
  };

  return (
    <>
      <PageHeader title="Calendar" description="Paydays, bills and daily spending at a glance." />
      {error && <Alert tone="error" className="mb-4">We couldn’t load the calendar. Please try again.</Alert>}
      <Card className="p-3 sm:p-6">
        <div className="mb-3 flex items-center justify-between">
          <Button variant="ghost" size="icon" onClick={() => go(-1)} aria-label="Previous month">
            <ChevronLeft className="h-5 w-5" aria-hidden />
          </Button>
          <h2 className="text-lg font-semibold" aria-live="polite">
            {formatDate(month, locale, { month: 'long', year: 'numeric' })}
          </h2>
          <Button variant="ghost" size="icon" onClick={() => go(1)} aria-label="Next month">
            <ChevronRight className="h-5 w-5" aria-hidden />
          </Button>
        </div>
        {isLoading && <Spinner label="Loading calendar" />}
        <table className="w-full table-fixed border-collapse" aria-label="Month calendar">
          <thead>
            <tr>
              {WEEKDAYS.map((d, i) => (
                <th key={d} scope="col" className="pb-2 text-xs font-medium text-text-secondary">
                  <abbr title={WEEKDAYS_LONG[i]} className="no-underline">{d}</abbr>
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {weeks.map((week) => (
              <tr key={week[0]}>
                {week.map((day) => {
                  const info = byDay.get(day);
                  const inMonth = day.slice(0, 7) === month.slice(0, 7);
                  const billCount = info?.bills.length ?? 0;
                  const incomeCount = info?.income.length ?? 0;
                  const summary = [
                    billCount ? `${billCount} bill${billCount > 1 ? 's' : ''} due` : null,
                    incomeCount ? `${incomeCount} payday${incomeCount > 1 ? 's' : ''}` : null,
                    info?.spent ? `${money(info.spent, currency)} spent` : null,
                  ].filter(Boolean).join(', ');
                  return (
                    <td key={day} className="p-0.5 align-top">
                      <button
                        type="button"
                        onClick={() => setSelected(day)}
                        aria-pressed={selected === day}
                        aria-label={`${formatDate(day, locale, { weekday: 'long', month: 'long', day: 'numeric' })}${day === today ? ', today' : ''}${summary ? `: ${summary}` : ''}`}
                        className={cn(
                          'flex h-16 w-full flex-col items-start gap-1 rounded-md border p-1.5 text-left sm:h-24',
                          selected === day ? 'border-primary bg-primary-light/40' : 'border-transparent hover:bg-background',
                          !inMonth && 'text-text-secondary',
                        )}
                      >
                        <span className={cn('flex h-6 w-6 items-center justify-center rounded-full text-sm', day === today && 'bg-primary font-semibold text-primary-foreground')}>
                          {Number(day.slice(8))}
                        </span>
                        <span className="flex flex-wrap gap-1" aria-hidden>
                          {incomeCount > 0 && <span className="h-2 w-2 rounded-full bg-success" />}
                          {billCount > 0 && (
                            <span className={cn('h-2 w-2 rounded-full', info!.bills.some((b) => b.status === 'OVERDUE') ? 'bg-danger' : info!.bills.every((b) => b.status === 'PAID') ? 'bg-secondary' : 'bg-warning')} />
                          )}
                        </span>
                        {info?.spent && (
                          <span className="hidden text-xs tabular-nums text-text-secondary sm:block" aria-hidden>
                            {money(info.spent, currency)}
                          </span>
                        )}
                      </button>
                    </td>
                  );
                })}
              </tr>
            ))}
          </tbody>
        </table>
        <ul className="mt-3 flex flex-wrap gap-4 text-xs text-text-secondary" aria-label="Legend">
          <li className="flex items-center gap-1.5"><span className="h-2 w-2 rounded-full bg-success" aria-hidden /> Payday</li>
          <li className="flex items-center gap-1.5"><span className="h-2 w-2 rounded-full bg-warning" aria-hidden /> Bill due</li>
          <li className="flex items-center gap-1.5"><span className="h-2 w-2 rounded-full bg-secondary" aria-hidden /> Bill paid</li>
          <li className="flex items-center gap-1.5"><span className="h-2 w-2 rounded-full bg-danger" aria-hidden /> Past due</li>
        </ul>
      </Card>

      <section className="mt-6" aria-labelledby="selected-day" aria-live="polite">
        <h2 id="selected-day" className="mb-3 text-lg">
          {formatDate(selected, locale, { weekday: 'long', month: 'long', day: 'numeric' })}
        </h2>
        {!sel || (sel.bills.length === 0 && sel.income.length === 0 && !sel.spent) ? (
          <p className="text-sm text-text-secondary">Nothing scheduled or recorded on this day.</p>
        ) : (
          <Card className="p-0">
            <ul className="divide-y divide-border">
              {sel.income.map((i) => (
                <li key={i.id} className="flex items-center justify-between gap-3 px-4 py-3">
                  <span className="flex flex-wrap items-center gap-2"><span className="font-medium">{i.sourceName}</span><IncomeStatusBadge status={i.status} late={i.late} /></span>
                  <Amount value={i.receivedAmount ?? i.expectedAmount} currency={i.currency} direction={i.status === 'RECEIVED' ? 'CREDIT' : undefined} />
                </li>
              ))}
              {sel.bills.map((b) => (
                <li key={b.id} className="flex items-center justify-between gap-3 px-4 py-3">
                  <span className="flex flex-wrap items-center gap-2"><span className="font-medium">{b.billName}</span><BillStatusBadge status={b.status} /></span>
                  <Amount value={b.amount} currency={b.currency} />
                </li>
              ))}
              {sel.spent && (
                <li className="flex items-center justify-between gap-3 px-4 py-3">
                  <span className="text-text-secondary">Spent this day</span>
                  <Amount value={sel.spent} currency={currency} />
                </li>
              )}
            </ul>
          </Card>
        )}
        <p className="mt-3 text-sm text-text-secondary">Manage paydays on the Income page and bills on the Bills page.</p>
      </section>
    </>
  );
}
