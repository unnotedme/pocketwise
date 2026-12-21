'use client';

import { formatMoney, todayIn, type LocalDate } from '@pocketwise/types';
import { useCallback } from 'react';
import { useAuth } from './auth-context';

/** Formats a decimal-string amount; never converts money to floats for arithmetic. */
export function money(amount: string, currency: string, locale = 'en-CA'): string {
  return formatMoney(amount, currency, locale);
}

/** "Owed $320.00" style for liabilities, plain amount otherwise. */
export function balanceLabel(balance: string, currency: string, liability: boolean): string {
  if (liability && balance.startsWith('-')) return `${money(balance.slice(1), currency)} owed`;
  return money(balance, currency);
}

/** The user's "today" in their chosen timezone (not the browser's). */
export function useToday(): LocalDate {
  const { user } = useAuth();
  return todayIn(user?.timezone ?? 'America/Halifax');
}

export function useLocale(): string {
  const { user } = useAuth();
  return user?.locale ?? 'en-CA';
}

/** The user's calendar date for an instant (not the UTC date, which is tomorrow on evenings in Halifax). */
export function useLocalDateOf(): (instant: string) => LocalDate {
  const { user } = useAuth();
  const tz = user?.timezone ?? 'America/Halifax';
  return useCallback((instant: string) => todayIn(tz, new Date(instant)), [tz]);
}
