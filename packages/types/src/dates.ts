/**
 * Calendar-date helpers on ISO strings ("2026-12-20"). Dates are plain calendar days in the
 * user's timezone; we never round-trip them through Date objects in local time, which would shift
 * them across DST or timezone boundaries.
 */
import type { LocalDate } from './api';
import type { Frequency, Schedule } from './budgeting';

const ISO_DATE = /^(\d{4})-(\d{2})-(\d{2})$/;

function parts(date: LocalDate): [number, number, number] {
  const m = ISO_DATE.exec(date);
  if (!m) throw new Error(`Invalid date: ${date}`);
  return [Number(m[1]), Number(m[2]), Number(m[3])];
}

function toUtc(date: LocalDate): Date {
  const [y, m, d] = parts(date);
  return new Date(Date.UTC(y, m - 1, d));
}

function fromUtc(d: Date): LocalDate {
  return d.toISOString().slice(0, 10);
}

/** Today's date in an IANA timezone (defaults to the user's preference, not the device's). */
export function todayIn(timeZone: string, now: Date = new Date()): LocalDate {
  // en-CA formats as YYYY-MM-DD.
  return new Intl.DateTimeFormat('en-CA', { timeZone, year: 'numeric', month: '2-digit', day: '2-digit' }).format(now);
}

export function addDays(date: LocalDate, days: number): LocalDate {
  const d = toUtc(date);
  d.setUTCDate(d.getUTCDate() + days);
  return fromUtc(d);
}

export function daysBetween(from: LocalDate, to: LocalDate): number {
  return Math.round((toUtc(to).getTime() - toUtc(from).getTime()) / 86_400_000);
}

export function startOfMonth(date: LocalDate): LocalDate {
  const [y, m] = parts(date);
  return `${y}-${String(m).padStart(2, '0')}-01`;
}

export function endOfMonth(date: LocalDate): LocalDate {
  const [y, m] = parts(date);
  return fromUtc(new Date(Date.UTC(y, m, 0)));
}

export function addMonths(date: LocalDate, months: number): LocalDate {
  const [y, m, d] = parts(date);
  const first = new Date(Date.UTC(y, m - 1 + months, 1));
  const last = new Date(Date.UTC(first.getUTCFullYear(), first.getUTCMonth() + 1, 0)).getUTCDate();
  first.setUTCDate(Math.min(d, last));
  return fromUtc(first);
}

/** 0 = Sunday. */
export function dayOfWeek(date: LocalDate): number {
  return toUtc(date).getUTCDay();
}

/** Weeks (Sunday-first, PRD A5) covering the month of {@code date}: each week is 7 ISO dates. */
export function monthGrid(date: LocalDate): LocalDate[][] {
  const first = startOfMonth(date);
  const last = endOfMonth(date);
  let cursor = addDays(first, -dayOfWeek(first));
  const weeks: LocalDate[][] = [];
  while (cursor <= last) {
    const week: LocalDate[] = [];
    for (let i = 0; i < 7; i++) {
      week.push(cursor);
      cursor = addDays(cursor, 1);
    }
    weeks.push(week);
  }
  return weeks;
}

export function formatDate(
  date: LocalDate,
  locale = 'en-CA',
  options: Intl.DateTimeFormatOptions = { month: 'short', day: 'numeric' },
): string {
  return new Intl.DateTimeFormat(locale, { ...options, timeZone: 'UTC' }).format(toUtc(date));
}

/** "Today", "Tomorrow", "Yesterday", "in 3 days", "4 days ago", or a short date beyond a week. */
export function relativeDay(date: LocalDate, today: LocalDate, locale = 'en-CA'): string {
  const diff = daysBetween(today, date);
  if (diff === 0) return 'Today';
  if (diff === 1) return 'Tomorrow';
  if (diff === -1) return 'Yesterday';
  if (diff > 1 && diff <= 7) return `in ${diff} days`;
  if (diff < -1 && diff >= -7) return `${-diff} days ago`;
  return formatDate(date, locale);
}

/** For use mid-sentence ("Due tomorrow", "Due Jan 18"): lowercases the relative words only, never a month name. */
export function relativeDayInSentence(date: LocalDate, today: LocalDate, locale = 'en-CA'): string {
  const label = relativeDay(date, today, locale);
  return label === 'Today' || label === 'Tomorrow' || label === 'Yesterday' ? label.toLowerCase() : label;
}

export const FREQUENCY_LABELS: Record<Frequency, string> = {
  ONCE: 'One time',
  WEEKLY: 'Weekly',
  BIWEEKLY: 'Every 2 weeks',
  TWICE_MONTHLY: 'Twice a month',
  MONTHLY: 'Monthly',
  QUARTERLY: 'Every 3 months',
  ANNUALLY: 'Yearly',
  IRREGULAR: 'Irregular',
};

function ordinal(n: number): string {
  if (n >= 31) return 'last day';
  const suffix = n % 10 === 1 && n !== 11 ? 'st' : n % 10 === 2 && n !== 12 ? 'nd' : n % 10 === 3 && n !== 13 ? 'rd' : 'th';
  return `${n}${suffix}`;
}

const WEEKDAYS = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];

/** Plain-language schedule, e.g. "Every 2 weeks on Friday" or "Monthly on the last day". */
export function describeSchedule(s: Schedule, locale = 'en-CA'): string {
  const interval = s.interval ?? 1;
  const day = s.dayOfMonth ?? parts(s.startDate)[2];
  switch (s.frequency) {
    case 'ONCE':
      return `Once on ${formatDate(s.startDate, locale, { month: 'short', day: 'numeric', year: 'numeric' })}`;
    case 'IRREGULAR':
      return 'No fixed schedule';
    case 'WEEKLY':
      return `${interval === 1 ? 'Every week' : `Every ${interval} weeks`} on ${WEEKDAYS[dayOfWeek(s.startDate)]}`;
    case 'BIWEEKLY':
      return `${interval === 1 ? 'Every 2 weeks' : `Every ${interval * 2} weeks`} on ${WEEKDAYS[dayOfWeek(s.startDate)]}`;
    case 'TWICE_MONTHLY':
      return `Twice a month on the ${ordinal(s.dayOfMonth ?? 15)} and ${ordinal(s.secondDayOfMonth ?? 31)}`;
    case 'MONTHLY':
      return `${interval === 1 ? 'Monthly' : `Every ${interval} months`} on the ${ordinal(day)}`;
    case 'QUARTERLY':
      return `Every ${interval * 3} months on the ${ordinal(day)}`;
    case 'ANNUALLY':
      return `${interval === 1 ? 'Every year' : `Every ${interval} years`} on ${formatDate(s.startDate, locale)}`;
  }
}
