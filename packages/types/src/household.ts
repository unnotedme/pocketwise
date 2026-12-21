/** Wire types for Milestone 3: households, budgets, savings goals, contributions. */
import type { Instant, LocalDate, UUID } from './api';
import type { AmountBasis, BillOccurrence, Transaction } from './budgeting';

export type HouseholdRole = 'OWNER' | 'MEMBER';
export type PlanScope = 'PERSONAL' | 'HOUSEHOLD';

export interface HouseholdMember {
  userId: UUID;
  displayName: string;
  email: string;
  role: HouseholdRole;
  joinedAt: Instant;
  me: boolean;
}

export interface SentInvitation {
  id: UUID;
  email: string;
  invitedByName: string;
  createdAt: Instant;
  expiresAt: Instant;
}

export interface Household {
  id: UUID;
  name: string;
  currency: string;
  myRole: HouseholdRole;
  members: HouseholdMember[];
  pendingInvitations: SentInvitation[];
  createdAt: Instant;
}

export interface ReceivedInvitation {
  id: UUID;
  householdId: UUID;
  householdName: string;
  invitedByName: string;
  expiresAt: Instant;
}

export interface MyHousehold {
  household: Household | null;
  /** Listed only once your email is verified. */
  invitations: ReceivedInvitation[];
  emailVerified: boolean;
}

export interface HouseholdMemberSummary {
  userId: UUID;
  displayName: string;
  role: HouseholdRole;
  me: boolean;
  sharedSpent: string;
  /** Null when they haven't shared any income. */
  sharedIncomeMonthly: string | null;
  billsResponsibleMonthly: string;
}

export interface HouseholdSummary {
  householdId: UUID;
  name: string;
  currency: string;
  today: LocalDate;
  monthStart: LocalDate;
  monthEnd: LocalDate;
  sharedSpent: string;
  /** Average monthly cost of active shared bills. */
  sharedBillsMonthly: string;
  billsThisMonth: string;
  billsPaidThisMonth: string;
  members: HouseholdMemberSummary[];
  upcomingBills: BillOccurrence[];
  budgets: Budget[];
  goals: SavingsGoal[];
  recentShared: Transaction[];
  otherCurrenciesExcluded: boolean;
}

export const SPLIT_METHODS = ['EQUAL', 'INCOME', 'PERCENT', 'FIXED'] as const;
export type SplitMethod = (typeof SPLIT_METHODS)[number];

export const SPLIT_METHOD_LABELS: Record<SplitMethod, string> = {
  EQUAL: 'Split equally',
  INCOME: 'By income',
  PERCENT: 'Custom percentages',
  FIXED: 'Fixed amounts',
};

export interface ContributionRequest {
  method: SplitMethod;
  /** Defaults to the monthly cost of shared bills. Ignored for FIXED. */
  total?: string;
  basis?: AmountBasis;
  shares?: { userId: UUID; value: string }[];
}

export interface MemberContribution {
  userId: UUID;
  displayName: string;
  amount: string;
  /** Formatted with its sign, e.g. "60%" or "77.78%". */
  percent: string;
  basisAmount: string | null;
  explanation: string;
}

export interface ContributionResult {
  method: SplitMethod;
  total: string;
  currency: string;
  totalSource: string;
  basis: AmountBasis | null;
  members: MemberContribution[];
  steps: string[];
  notes: string[];
}

export type BudgetState = 'ON_TRACK' | 'NEARING' | 'OVER';

export interface Budget {
  id: UUID;
  scope: PlanScope;
  /** Null: an overall monthly budget. */
  categoryId: UUID | null;
  categoryName: string | null;
  amount: string;
  currency: string;
  warnAtPercent: number;
  monthStart: LocalDate;
  monthEnd: LocalDate;
  spent: string;
  /** Negative when over. */
  remaining: string;
  percentUsed: number;
  state: BudgetState;
  /** Judgment-free sentence, e.g. "You've used 92% of this budget. $8.00 left." */
  summary: string;
  editable: boolean;
}

export interface BudgetRequest {
  /** Create only; PERSONAL by default. */
  scope?: PlanScope;
  categoryId?: UUID | null;
  amount: string;
  warnAtPercent?: number;
}

export interface GoalContribution {
  id: UUID;
  amount: string;
  contributedOn: LocalDate;
  note: string | null;
  userId: UUID | null;
  userName: string;
  mine: boolean;
}

export interface SavingsGoal {
  id: UUID;
  scope: PlanScope;
  name: string;
  targetAmount: string;
  currency: string;
  targetDate: LocalDate | null;
  plannedMonthlyContribution: string | null;
  savedAmount: string;
  remainingAmount: string;
  percentComplete: number;
  reached: boolean;
  contributedThisMonth: string;
  /** Monthly amount that would reach the target by its date. */
  suggestedMonthly: string | null;
  recentContributions: GoalContribution[];
  editable: boolean;
}

export interface GoalRequest {
  scope?: PlanScope;
  name: string;
  targetAmount: string;
  targetDate?: LocalDate | null;
  plannedMonthlyContribution?: string | null;
}

export interface ContributionToGoalRequest {
  /** Negative for a withdrawal. */
  amount: string;
  contributedOn?: LocalDate;
  note?: string | null;
}
