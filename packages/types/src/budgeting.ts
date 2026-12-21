/** Wire types for personal budgeting (Milestone 2). Mirrors the Java DTOs. Amounts are decimal strings. */
import type { Instant, LocalDate, UUID } from './api';

/** PRIVATE: only you. SHARED: read-only to the other members of your household. */
export type Ownership = 'PRIVATE' | 'SHARED';
export type RecordScope = 'MINE' | 'HOUSEHOLD';

export const CATEGORY_KINDS = ['EXPENSE', 'INCOME'] as const;
export type CategoryKind = (typeof CATEGORY_KINDS)[number];

export interface Category {
  id: UUID;
  name: string;
  kind: CategoryKind;
  /** Icon key from the shared icon set (lucide names). */
  icon: string;
  color: string;
  system: boolean;
  archived: boolean;
}

export interface CreateCategoryRequest {
  name: string;
  kind: CategoryKind;
  icon?: string;
  color?: string;
}

export interface UpdateCategoryRequest {
  name?: string;
  icon?: string;
  color?: string;
  archived?: boolean;
}

export const ACCOUNT_TYPES = [
  'CHEQUING',
  'SAVINGS',
  'CREDIT_CARD',
  'LINE_OF_CREDIT',
  'CASH',
  'INVESTMENT',
  'OTHER',
] as const;
export type AccountType = (typeof ACCOUNT_TYPES)[number];
export const LIABILITY_ACCOUNT_TYPES: readonly AccountType[] = ['CREDIT_CARD', 'LINE_OF_CREDIT'];

export const ACCOUNT_TYPE_LABELS: Record<AccountType, string> = {
  CHEQUING: 'Chequing',
  SAVINGS: 'Savings',
  CREDIT_CARD: 'Credit card',
  LINE_OF_CREDIT: 'Line of credit',
  CASH: 'Cash',
  INVESTMENT: 'Investment',
  OTHER: 'Other',
};

export interface Account {
  id: UUID;
  name: string;
  type: AccountType;
  liability: boolean;
  currency: string;
  institutionName: string | null;
  /** Last four digits only. */
  mask: string | null;
  /** Signed: money owed on a credit card is negative. */
  currentBalance: string;
  balanceStatedAt: Instant;
  includeInAvailable: boolean;
  archived: boolean;
  /** Set when linked to a bank: the balance is the bank's as of the last sync (balanceStatedAt). */
  connectionId: UUID | null;
  /** What the bank says can be spent; null when it doesn't say or the account isn't linked. */
  availableBalance: string | null;
}

export interface CreateAccountRequest {
  name: string;
  type: AccountType;
  currency?: string;
  institutionName?: string;
  mask?: string;
  currentBalance: string;
  includeInAvailable?: boolean;
}

export interface UpdateAccountRequest {
  name?: string;
  type?: AccountType;
  institutionName?: string;
  mask?: string;
  includeInAvailable?: boolean;
  archived?: boolean;
}

export const TRANSACTION_DIRECTIONS = ['DEBIT', 'CREDIT', 'TRANSFER'] as const;
export type TransactionDirection = (typeof TRANSACTION_DIRECTIONS)[number];

export const PAYMENT_METHODS = [
  'DEBIT_CARD',
  'CREDIT_CARD',
  'CASH',
  'E_TRANSFER',
  'PRE_AUTHORIZED',
  'CHEQUE',
  'OTHER',
] as const;
export type PaymentMethod = (typeof PAYMENT_METHODS)[number];

export const PAYMENT_METHOD_LABELS: Record<PaymentMethod, string> = {
  DEBIT_CARD: 'Debit card',
  CREDIT_CARD: 'Credit card',
  CASH: 'Cash',
  E_TRANSFER: 'Interac e-Transfer',
  PRE_AUTHORIZED: 'Pre-authorized debit',
  CHEQUE: 'Cheque',
  OTHER: 'Other',
};

export type TransactionStatus = 'PENDING' | 'POSTED';
export type TransactionSource = 'MANUAL' | 'BANK_IMPORT' | 'RECURRING' | 'ADJUSTMENT';

export interface TransactionLink {
  type: 'BILL_PAYMENT' | 'INCOME';
  occurrenceId: UUID;
  name: string;
}

export interface Transaction {
  id: UUID;
  description: string;
  amount: string;
  currency: string;
  direction: TransactionDirection;
  transactionDate: LocalDate;
  accountId: UUID | null;
  transferAccountId: UUID | null;
  categoryId: UUID | null;
  paymentMethod: PaymentMethod | null;
  status: TransactionStatus;
  source: TransactionSource;
  notes: string | null;
  link: TransactionLink | null;
  createdAt: Instant;
  ownership: Ownership;
  ownerUserId: UUID;
  /** Set for shared transactions. */
  ownerName: string | null;
  /** Lets other members label a category that is custom to the owner. */
  categoryName: string | null;
  /** False for another member's shared transaction (read-only; account details withheld). */
  editable: boolean;
  /** From (or confirmed by) a bank connection: amount, date, direction and account follow the bank. */
  fromBank: boolean;
  /** Entered by the user, then confirmed by the bank. */
  bankMatched: boolean;
}

export interface TransactionRequest {
  description: string;
  amount: string;
  direction?: TransactionDirection;
  transactionDate?: LocalDate;
  accountId?: UUID | null;
  transferAccountId?: UUID | null;
  categoryId?: UUID | null;
  currency?: string;
  paymentMethod?: PaymentMethod | null;
  status?: TransactionStatus;
  notes?: string | null;
  /** Omit to keep the current sharing (PRIVATE for new records). */
  ownership?: Ownership;
}

export interface TransactionFilter {
  /** MINE (default): everything you entered. HOUSEHOLD: every member's shared transactions. */
  scope?: RecordScope;
  from?: LocalDate;
  to?: LocalDate;
  accountId?: UUID;
  categoryId?: UUID;
  direction?: TransactionDirection;
  q?: string;
  uncategorized?: boolean;
  page?: number;
  size?: number;
}

export const FREQUENCIES = [
  'ONCE',
  'WEEKLY',
  'BIWEEKLY',
  'TWICE_MONTHLY',
  'MONTHLY',
  'QUARTERLY',
  'ANNUALLY',
  'IRREGULAR',
] as const;
export type Frequency = (typeof FREQUENCIES)[number];

export interface Schedule {
  frequency: Frequency;
  interval?: number | null;
  /** First occurrence: the next payday or next due date. */
  startDate: LocalDate;
  /** 1–31; days past a month's end clamp to its last day (31 = last day). */
  dayOfMonth?: number | null;
  /** Twice-monthly only. */
  secondDayOfMonth?: number | null;
  endDate?: LocalDate | null;
}

export const INCOME_TYPES = [
  'EMPLOYMENT',
  'SELF_EMPLOYMENT',
  'GOVERNMENT_BENEFIT',
  'PENSION',
  'INVESTMENT',
  'OTHER',
] as const;
export type IncomeType = (typeof INCOME_TYPES)[number];

export const INCOME_TYPE_LABELS: Record<IncomeType, string> = {
  EMPLOYMENT: 'Job (salary or wages)',
  SELF_EMPLOYMENT: 'Self-employment',
  GOVERNMENT_BENEFIT: 'Government benefit',
  PENSION: 'Pension',
  INVESTMENT: 'Investment income',
  OTHER: 'Other',
};

export type AmountBasis = 'NET' | 'GROSS';

export interface IncomeSource {
  id: UUID;
  name: string;
  type: IncomeType;
  amount: string;
  currency: string;
  amountBasis: AmountBasis;
  accountId: UUID | null;
  categoryId: UUID | null;
  schedule: Schedule;
  active: boolean;
  notes: string | null;
  nextExpectedDate: LocalDate | null;
  ownership: Ownership;
}

export interface IncomeSourceRequest {
  name: string;
  type: IncomeType;
  amount: string;
  currency?: string;
  amountBasis?: AmountBasis;
  accountId?: UUID | null;
  categoryId?: UUID | null;
  schedule: Schedule;
  active?: boolean;
  notes?: string | null;
  ownership?: Ownership;
}

export type IncomeOccurrenceStatus = 'EXPECTED' | 'RECEIVED' | 'MISSED';

export interface IncomeOccurrence {
  id: UUID;
  sourceId: UUID;
  sourceName: string;
  expectedDate: LocalDate;
  expectedAmount: string;
  currency: string;
  status: IncomeOccurrenceStatus;
  /** Still expected after its date. */
  late: boolean;
  receivedAmount: string | null;
  receivedOn: LocalDate | null;
  transactionId: UUID | null;
  accountId: UUID | null;
}

export interface ReceiveIncomeRequest {
  amount?: string;
  receivedOn?: LocalDate;
  accountId?: UUID | null;
  /** Default true: also records an income transaction. */
  recordTransaction?: boolean;
}

export type BillStatus = 'ACTIVE' | 'CANCELLED';

export interface Bill {
  id: UUID;
  name: string;
  amount: string;
  currency: string;
  categoryId: UUID | null;
  accountId: UUID | null;
  schedule: Schedule;
  autopay: boolean;
  reminderDaysBefore: number;
  status: BillStatus;
  notes: string | null;
  nextDueDate: LocalDate | null;
  ownership: Ownership;
  ownerUserId: UUID;
  /** Who is expected to pay: the owner unless a member is assigned. */
  responsibleUserId: UUID;
  editable: boolean;
}

export interface BillRequest {
  name: string;
  amount: string;
  currency?: string;
  categoryId?: UUID | null;
  accountId?: UUID | null;
  schedule: Schedule;
  autopay?: boolean;
  reminderDaysBefore?: number;
  notes?: string | null;
  ownership?: Ownership;
  /** Shared bills only; null/omitted means you. */
  responsibleUserId?: UUID | null;
}

export type BillOccurrenceStatus = 'UPCOMING' | 'DUE' | 'OVERDUE' | 'PAID' | 'SKIPPED';

export interface BillPayment {
  id: UUID;
  amount: string;
  paidOn: LocalDate;
  transactionId: UUID | null;
  paidByUserId: UUID;
}

export interface BillOccurrence {
  id: UUID;
  billId: UUID;
  billName: string;
  dueDate: LocalDate;
  amount: string;
  paidAmount: string;
  remainingAmount: string;
  currency: string;
  status: BillOccurrenceStatus;
  autopay: boolean;
  categoryId: UUID | null;
  accountId: UUID | null;
  payments: BillPayment[];
  ownership: Ownership;
  ownerUserId: UUID;
  responsibleUserId: UUID;
  /** The viewer owns the bill (may change the amount or skip). Any member may pay a shared bill. */
  editable: boolean;
}

export interface PayBillRequest {
  amount?: string;
  paidOn?: LocalDate;
  accountId?: UUID | null;
  /** Default true: also records an expense transaction. */
  recordTransaction?: boolean;
}

export interface Dashboard {
  today: LocalDate;
  currency: string;
  setup: { hasAccounts: boolean; hasIncomeSources: boolean; hasBills: boolean; hasTransactions: boolean };
  balances: { total: string; includedInAvailable: string; accountCount: number };
  availableToSpend: {
    /** Null when no account counts toward available-to-spend. */
    amount: string | null;
    includedBalance: string;
    billsDue: string;
    overdueBills: string;
    plannedSavings: string;
    billCount: number;
    billsThrough: LocalDate;
    basis: 'NEXT_PAYDAY' | 'END_OF_MONTH';
    nextPayday: { date: LocalDate; amount: string; sourceName: string; occurrenceId: UUID } | null;
  };
  month: {
    start: LocalDate;
    end: LocalDate;
    spent: string;
    incomeReceived: string;
    incomeScheduled: string;
    billsTotal: string;
    billsPaid: string;
  };
  spendingByCategory: { categoryId: UUID | null; amount: string }[];
  upcomingBills: BillOccurrence[];
  upcomingIncome: IncomeOccurrence[];
  recentTransactions: Transaction[];
  otherCurrenciesExcluded: boolean;
}

export interface CalendarRange {
  from: LocalDate;
  to: LocalDate;
  today: LocalDate;
  currency: string;
  bills: BillOccurrence[];
  income: IncomeOccurrence[];
  days: { date: LocalDate; spent: string; income: string }[];
}
