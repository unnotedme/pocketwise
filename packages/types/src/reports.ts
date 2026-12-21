import type { LocalDate, UUID } from './api';

/** Reports (Phase 6). Amounts are decimal strings in `currency`. */
export interface MonthTotals {
  /** "2026-12" */
  month: string;
  income: string;
  spent: string;
  net: string;
  /** The month isn't over yet. */
  partial: boolean;
}

export interface CategorySpend {
  /** null: spending without a category. */
  categoryId: UUID | null;
  name: string;
  color: string;
  amount: string;
  percent: number;
}

export interface CategoryTrend {
  categoryId: UUID | null;
  name: string;
  color: string;
  /** One per month in `months`, oldest first. */
  amounts: string[];
}

export interface OwnershipSplit {
  yourPrivate: string;
  yourShared: string;
  /** Every member's shared spending; null without a household (or one in another currency). */
  householdShared: string | null;
  householdName: string | null;
}

export interface Report {
  currency: string;
  from: LocalDate;
  to: LocalDate;
  /** The month the breakdowns are for, "YYYY-MM". */
  month: string;
  otherCurrenciesExcluded: boolean;
  hasData: boolean;
  months: MonthTotals[];
  categories: CategorySpend[];
  trends: CategoryTrend[];
  ownership: OwnershipSplit;
}

/** "2026-12" → "Dec" (or "Dec 2026" with `withYear`), in the user's locale. */
export function monthLabel(month: string, locale = 'en-CA', withYear = false): string {
  const [y, m] = month.split('-').map(Number);
  return new Intl.DateTimeFormat(locale, { month: 'short', ...(withYear ? { year: 'numeric' } : {}), timeZone: 'UTC' }).format(
    new Date(Date.UTC(y!, m! - 1, 1)),
  );
}

/** The previous month, "YYYY-MM". */
export function previousMonth(month: string): string {
  const [y, m] = month.split('-').map(Number);
  const d = new Date(Date.UTC(y!, m! - 2, 1));
  return `${d.getUTCFullYear()}-${String(d.getUTCMonth() + 1).padStart(2, '0')}`;
}
