// Phase 8 "money tools": category rules, statement import, recurring-charge suggestions,
// the balance forecast with "Can I afford this?", and household settle-up.
// Money is always a decimal string; dates are YYYY-MM-DD.

import type { Frequency, TransactionDirection } from './budgeting';

// ---------------------------------------------------------------- category rules

export interface CategoryRule {
  id: string;
  /** Lowercase text matched anywhere in a transaction description. */
  matchText: string;
  categoryId: string;
  categoryName: string;
  /** Set on create/update when applyToExisting was asked for: uncategorized transactions it filled in. */
  appliedCount: number | null;
}

export interface CategoryRuleRequest {
  matchText: string;
  categoryId: string;
  /** Also categorize existing uncategorized transactions that match. */
  applyToExisting?: boolean;
}

// ---------------------------------------------------------------- statement import

export type StatementFormat = 'CSV' | 'OFX';
export type DateOrder = 'YMD' | 'MDY' | 'DMY';
export type ImportRowStatus = 'NEW' | 'ALREADY_IMPORTED' | 'POSSIBLE_DUPLICATE' | 'ERROR';

/** How a CSV was read; send a changed copy back with a preview to override the detection. */
export interface CsvLayout {
  delimiter: string | null;
  hasHeader: boolean | null;
  columns: string[] | null;
  dateColumn: number | null;
  descriptionColumns: number[] | null;
  amountColumn: number | null;
  debitColumn: number | null;
  creditColumn: number | null;
  dateOrder: DateOrder | null;
  /** Credit card exports often show purchases as positive and payments as negative. */
  negativeIsMoneyIn: boolean | null;
}

export interface ImportPreviewRow {
  line: number;
  date: string | null;
  description: string | null;
  amount: string | null;
  direction: TransactionDirection | null;
  fingerprint: string | null;
  suggestedCategoryId: string | null;
  status: ImportRowStatus;
  message: string | null;
}

export interface ImportPreview {
  fileName: string;
  format: StatementFormat;
  layout: CsvLayout | null;
  /** The first few raw rows, for the column picker. */
  sample: string[][];
  rows: ImportPreviewRow[];
  counts: { total: number; newRows: number; alreadyImported: number; possibleDuplicates: number; errors: number };
  warnings: string[];
  accountCurrency: string;
}

export interface ImportRowRequest {
  date: string;
  description: string;
  amount: string;
  direction: TransactionDirection;
  categoryId?: string | null;
  fingerprint: string;
}

export interface ImportRequest {
  accountId: string;
  fileName: string;
  format: StatementFormat;
  rows: ImportRowRequest[];
}

export interface StatementImport {
  id: string;
  accountId: string;
  accountName: string;
  fileName: string;
  format: StatementFormat;
  importedCount: number;
  skippedCount: number;
  createdAt: string;
  undoneAt: string | null;
}

// ---------------------------------------------------------------- recurring charges

export interface RecurringSuggestion {
  /** Stable merchant identity; send it back to dismiss. */
  merchantKey: string;
  name: string;
  frequency: Frequency;
  typicalAmount: string;
  /** True for utility-style bills whose amount changes. */
  amountVaries: boolean;
  lastDate: string;
  nextDate: string;
  count: number;
  categoryId: string | null;
  monthlyEstimate: string;
  currency: string;
  transactionIds: string[];
}

// ---------------------------------------------------------------- forecast

export type ForecastEventType = 'BILL' | 'INCOME' | 'SAVINGS' | 'LIKELY_BILL' | 'PURCHASE';

export interface ForecastEvent {
  type: ForecastEventType;
  label: string;
  /** Signed: money in positive, money out negative. */
  amount: string;
  /** Due before today, counted today. */
  overdue: boolean;
}

export interface ForecastDay {
  date: string;
  /** Projected end-of-day balance. */
  balance: string;
  /** Estimated everyday spending that day. */
  everyday: string;
  events: ForecastEvent[];
}

export interface Forecast {
  /** False when no account counts toward available to spend; nothing else is set then. */
  available: boolean;
  today: string;
  currency: string;
  startingBalance: string | null;
  accountCount: number;
  /** Null with under two weeks of history, or when left out. */
  everydayPerDay: string | null;
  includesEveryday: boolean;
  lowestBalance: string | null;
  lowestDate: string | null;
  firstBelowZero: string | null;
  nextPayday: string | null;
  lowestBeforePayday: string | null;
  lowestBeforePaydayDate: string | null;
  days: ForecastDay[];
}

export type AffordVerdict = 'COMFORTABLE' | 'TIGHT' | 'ONLY_BY_PAUSING_SAVINGS' | 'SHORT';

export interface AffordRequest {
  amount: string;
  /** Default today. */
  date?: string | null;
  description?: string | null;
  includeEveryday?: boolean;
}

export interface AffordResult {
  verdict: AffordVerdict;
  amount: string;
  date: string;
  description: string;
  currency: string;
  lowestWithout: string;
  lowestWithoutDate: string;
  lowestWith: string;
  lowestWithDate: string;
  firstBelowZero: string | null;
  shortfall: string | null;
  /** The buffer "comfortable" keeps: a week of everyday spending, at least $100. */
  cushion: string;
  availableToSpend: string | null;
  /** Set when the purchase falls before the next payday. */
  availableAfter: string | null;
  nextPayday: string | null;
  /** A later payday on which it would be comfortable. */
  betterDate: string | null;
  everydayPerDay: string | null;
}

// ---------------------------------------------------------------- settle-up

export interface MemberBalance {
  userId: string;
  name: string;
  currentMember: boolean;
  paid: string;
  share: string;
  settledOut: string;
  settledIn: string;
  /** Positive: the household owes them. Negative: they owe. */
  net: string;
}

export interface SuggestedPayment {
  fromUserId: string;
  fromName: string;
  toUserId: string;
  toName: string;
  amount: string;
}

export interface Settlement {
  id: string;
  fromUserId: string;
  fromName: string;
  toUserId: string;
  toName: string;
  amount: string;
  currency: string;
  settledOn: string;
  note: string | null;
  recordedByUserId: string;
  canDelete: boolean;
}

export interface SettleUp {
  currency: string;
  sharedTransactionCount: number;
  /** You first. */
  members: MemberBalance[];
  suggested: SuggestedPayment[];
  recentSettlements: Settlement[];
}

export interface SettlementRequest {
  fromUserId: string;
  toUserId: string;
  amount: string;
  settledOn?: string | null;
  note?: string | null;
}
