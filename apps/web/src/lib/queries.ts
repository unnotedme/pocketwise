'use client';

import type { BankConnection, LocalDate, RecordScope, TransactionFilter } from '@pocketwise/types';
import { keepPreviousData, useQuery, useQueryClient } from '@tanstack/react-query';
import { useCallback } from 'react';
import { api } from './api';

/**
 * Every finance query lives under the "finance" prefix, so one invalidation after any change keeps
 * balances, the dashboard and the calendar consistent (amounts derive from each other server-side).
 */
export const financeKeys = {
  all: ['finance'] as const,
  categories: ['finance', 'categories'] as const,
  accounts: ['finance', 'accounts'] as const,
  dashboard: ['finance', 'dashboard'] as const,
  transactions: (filter: TransactionFilter) => ['finance', 'transactions', filter] as const,
  incomeSources: ['finance', 'income-sources'] as const,
  incomeOccurrences: (from: LocalDate, to: LocalDate) => ['finance', 'income-occurrences', from, to] as const,
  bills: (scope: RecordScope = 'MINE') => ['finance', 'bills', scope] as const,
  billOccurrences: (from: LocalDate, to: LocalDate, scope: RecordScope = 'MINE') =>
    ['finance', 'bill-occurrences', from, to, scope] as const,
  household: ['finance', 'household'] as const,
  householdSummary: ['finance', 'household', 'summary'] as const,
  budgets: (month?: string) => ['finance', 'budgets', month ?? 'current'] as const,
  goals: ['finance', 'goals'] as const,
  calendar: (from: LocalDate, to: LocalDate) => ['finance', 'calendar', from, to] as const,
  bankStatus: ['finance', 'bank', 'status'] as const,
  bankConnections: ['finance', 'bank', 'connections'] as const,
  categoryRules: ['finance', 'category-rules'] as const,
  imports: ['finance', 'imports'] as const,
  recurring: ['finance', 'recurring-suggestions'] as const,
  forecast: (days: number, everyday: boolean) => ['finance', 'forecast', days, everyday] as const,
  settleUp: ['finance', 'household', 'settle-up'] as const,
};

export function useInvalidateFinance() {
  const client = useQueryClient();
  return useCallback(() => client.invalidateQueries({ queryKey: financeKeys.all }), [client]);
}

export const useCategories = () =>
  useQuery({ queryKey: financeKeys.categories, queryFn: api.categories.list, staleTime: 5 * 60_000 });

export const useAccounts = () => useQuery({ queryKey: financeKeys.accounts, queryFn: api.accounts.list });

export const useBankStatus = () =>
  useQuery({ queryKey: financeKeys.bankStatus, queryFn: api.bank.status, staleTime: 60_000 });

export const useBankConnections = (enabled = true) =>
  useQuery({
    queryKey: financeKeys.bankConnections,
    queryFn: api.bank.connections,
    enabled,
    // A bank connected moments ago is still sending its history: keep the list current without a manual refresh.
    refetchInterval: (q) => (q.state.data?.some(isNewBankConnection) ? 15_000 : false),
  });

const isNewBankConnection = (c: BankConnection) => !c.mock && Date.now() - Date.parse(c.connectedAt) < 15 * 60_000;

export const useDashboard = () => useQuery({ queryKey: financeKeys.dashboard, queryFn: api.dashboard });

export const useTransactions = (filter: TransactionFilter) =>
  useQuery({
    queryKey: financeKeys.transactions(filter),
    queryFn: () => api.transactions.list(filter),
    placeholderData: keepPreviousData,
  });

export const useIncomeSources = () => useQuery({ queryKey: financeKeys.incomeSources, queryFn: api.income.sources });

export const useIncomeOccurrences = (from: LocalDate, to: LocalDate) =>
  useQuery({ queryKey: financeKeys.incomeOccurrences(from, to), queryFn: () => api.income.occurrences(from, to) });

export const useBills = (scope: RecordScope = 'MINE') =>
  useQuery({ queryKey: financeKeys.bills(scope), queryFn: () => api.bills.list(scope) });

export const useBillOccurrences = (from: LocalDate, to: LocalDate, scope: RecordScope = 'MINE', enabled = true) =>
  useQuery({
    queryKey: financeKeys.billOccurrences(from, to, scope),
    queryFn: () => api.bills.occurrences(from, to, scope),
    enabled,
  });

/** The signed-in user's household (null when none) and their received invitations. */
export const useMyHousehold = () => useQuery({ queryKey: financeKeys.household, queryFn: api.household.mine });

export const useHouseholdSummary = (enabled: boolean) =>
  useQuery({ queryKey: financeKeys.householdSummary, queryFn: api.household.summary, enabled });

export const useBudgets = (month?: string) =>
  useQuery({ queryKey: financeKeys.budgets(month), queryFn: () => api.budgets.list(month), placeholderData: keepPreviousData });

export const useGoals = () => useQuery({ queryKey: financeKeys.goals, queryFn: api.goals.list });

export const useCalendar = (from: LocalDate, to: LocalDate) =>
  useQuery({
    queryKey: financeKeys.calendar(from, to),
    queryFn: () => api.calendar(from, to),
    placeholderData: keepPreviousData,
  });

export const useCategoryRules = () => useQuery({ queryKey: financeKeys.categoryRules, queryFn: api.categoryRules.list });

export const useImports = () => useQuery({ queryKey: financeKeys.imports, queryFn: api.imports.list });

export const useRecurringSuggestions = () =>
  useQuery({ queryKey: financeKeys.recurring, queryFn: api.recurring.suggestions });

export const useForecast = (days: number, everyday: boolean) =>
  useQuery({
    queryKey: financeKeys.forecast(days, everyday),
    queryFn: () => api.forecast.get(days, everyday),
    placeholderData: keepPreviousData,
  });

export const useSettleUp = (enabled: boolean) =>
  useQuery({ queryKey: financeKeys.settleUp, queryFn: api.household.settleUp, enabled });
