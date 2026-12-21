import { addDays, formatMoney, todayIn, type LocalDate } from '@pocketwise/types';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useCallback } from 'react';
import { api } from './api';
import { useAuth } from './auth';

/** All finance queries share one prefix so any write can refresh everything at once (mirrors web). */
export const financeKeys = {
  all: ['finance'] as const,
  dashboard: ['finance', 'dashboard'] as const,
  accounts: ['finance', 'accounts'] as const,
  categories: ['finance', 'categories'] as const,
  recent: (page: number) => ['finance', 'transactions', page] as const,
  agenda: (from: string, to: string) => ['finance', 'calendar', from, to] as const,
  household: ['finance', 'household'] as const,
  householdSummary: ['finance', 'household', 'summary'] as const,
  budgets: ['finance', 'budgets'] as const,
  goals: ['finance', 'goals'] as const,
  reports: (month: string, months: number) => ['finance', 'reports', month, months] as const,
  bankStatus: ['finance', 'bank', 'status'] as const,
  bankConnections: ['finance', 'bank', 'connections'] as const,
};

export function useInvalidateFinance() {
  const qc = useQueryClient();
  return useCallback(() => qc.invalidateQueries({ queryKey: financeKeys.all }), [qc]);
}

export const useDashboard = () => useQuery({ queryKey: financeKeys.dashboard, queryFn: () => api.dashboard() });
export const useAccounts = () => useQuery({ queryKey: financeKeys.accounts, queryFn: () => api.accounts.list() });
export const useCategories = () =>
  useQuery({ queryKey: financeKeys.categories, queryFn: () => api.categories.list(), staleTime: 5 * 60_000 });
export const useTransactionsPage = (page: number) =>
  useQuery({ queryKey: financeKeys.recent(page), queryFn: () => api.transactions.list({ page, size: 30 }) });
export function useAgenda(today: LocalDate, days = 30) {
  const from = addDays(today, -7);
  const to = addDays(today, days);
  return useQuery({ queryKey: financeKeys.agenda(from, to), queryFn: () => api.calendar(from, to) });
}

export const useBudgets = () => useQuery({ queryKey: financeKeys.budgets, queryFn: () => api.budgets.list() });
export const useGoals = () => useQuery({ queryKey: financeKeys.goals, queryFn: () => api.goals.list() });
export const useReport = (month: string, months: number) =>
  useQuery({ queryKey: financeKeys.reports(month, months), queryFn: () => api.reports({ month, months }) });

export const useBankStatus = () =>
  useQuery({ queryKey: financeKeys.bankStatus, queryFn: () => api.bank.status(), staleTime: 60_000 });
export const useBankConnections = (enabled: boolean) =>
  useQuery({ queryKey: financeKeys.bankConnections, queryFn: () => api.bank.connections(), enabled });

export const useMyHousehold = () => useQuery({ queryKey: financeKeys.household, queryFn: () => api.household.mine() });
export const useHouseholdSummary = (enabled: boolean) =>
  useQuery({ queryKey: financeKeys.householdSummary, queryFn: () => api.household.summary(), enabled });

export function useToday(): LocalDate {
  const { user } = useAuth();
  return todayIn(user?.timezone ?? 'America/Halifax');
}

export function useLocale(): string {
  const { user } = useAuth();
  return user?.locale ?? 'en-CA';
}

export const money = (amount: string, currency: string) => formatMoney(amount, currency);

/** Everyday account: first non-archived account that counts toward available-to-spend. */
export function useEverydayAccountId(): string | null {
  const { data } = useAccounts();
  return data?.find((a) => !a.archived && a.includeInAvailable)?.id ?? null;
}
