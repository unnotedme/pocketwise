/**
 * Shared Zod schemas for web and mobile forms. Rules mirror the API's Bean Validation
 * (the server remains the authority; these exist for fast, friendly feedback).
 */
import {
  ACCOUNT_TYPES,
  BUDGETING_MODES,
  CATEGORY_KINDS,
  FREQUENCIES,
  INCOME_TYPES,
  PAYMENT_METHODS,
  TRANSACTION_DIRECTIONS,
  isValidAmount,
} from '@pocketwise/types';
import { z } from 'zod';

export const PASSWORD_MIN = 10;
export const PASSWORD_MAX = 128;

export const SUPPORTED_CURRENCIES = ['CAD', 'USD', 'EUR', 'GBP', 'AUD', 'NZD', 'MXN', 'CHF'] as const;
export const DEFAULT_CURRENCY = 'CAD';
export const DEFAULT_TIMEZONE = 'America/Halifax';

export const emailSchema = z
  .string()
  .trim()
  .min(1, 'Enter your email address')
  .max(320, 'Email is too long')
  .pipe(z.email('Enter a valid email address'))
  .transform((v) => v.toLowerCase());

export const passwordSchema = z
  .string()
  .min(PASSWORD_MIN, `Use at least ${PASSWORD_MIN} characters`)
  .max(PASSWORD_MAX, `Use at most ${PASSWORD_MAX} characters`)
  .refine((v) => v.trim().length > 0, 'Password cannot be only spaces');

export const displayNameSchema = z
  .string()
  .trim()
  .min(1, 'Tell us what to call you')
  .max(100, 'Keep it under 100 characters');

export const currencySchema = z.enum(SUPPORTED_CURRENCIES, { message: 'Choose a supported currency' });

/**
 * The device's timezone if it names a region the server accepts (e.g. "America/Toronto"),
 * otherwise DEFAULT_TIMEZONE. Browsers on many Linux machines and privacy-hardened browsers
 * report plain "UTC" or "Etc/…", which would otherwise make sign-up fail.
 */
export function deviceTimezone(reported?: string | null): string {
  let zone = reported;
  if (zone === undefined) {
    try {
      zone = Intl.DateTimeFormat().resolvedOptions().timeZone;
    } catch {
      zone = null;
    }
  }
  if (!zone || zone.startsWith('Etc/') || !/^[A-Za-z]+\/[A-Za-z0-9_+\-/]+$/.test(zone)) return DEFAULT_TIMEZONE;
  return zone;
}

export const timezoneSchema = z
  .string()
  .min(1, 'Choose a timezone')
  .max(64)
  .regex(/^[A-Za-z]+\/[A-Za-z0-9_+\-/]+$/, 'Choose a timezone from the list');

export const budgetingModeSchema = z.enum(BUDGETING_MODES);

export const moneyAmountSchema = z
  .string()
  .trim()
  .refine(isValidAmount, 'Enter an amount like 12.34');

export const positiveMoneyAmountSchema = moneyAmountSchema.refine(
  (v) => !v.startsWith('-') && /[1-9]/.test(v),
  'Amount must be greater than zero',
);

export const loginSchema = z.object({
  email: emailSchema,
  password: z.string().min(1, 'Enter your password').max(PASSWORD_MAX),
});
export type LoginInput = z.input<typeof loginSchema>;

export const registerSchema = z.object({
  displayName: displayNameSchema,
  email: emailSchema,
  password: passwordSchema,
  acceptTerms: z.literal(true, { message: 'Please accept the terms to continue' }),
});
export type RegisterInput = z.input<typeof registerSchema>;

export const forgotPasswordSchema = z.object({ email: emailSchema });
export type ForgotPasswordInput = z.input<typeof forgotPasswordSchema>;

export const resetPasswordSchema = z
  .object({ newPassword: passwordSchema, confirmPassword: z.string() })
  .refine((v) => v.newPassword === v.confirmPassword, {
    path: ['confirmPassword'],
    message: 'Passwords do not match',
  });
export type ResetPasswordInput = z.input<typeof resetPasswordSchema>;

export const changePasswordSchema = z
  .object({ currentPassword: z.string().min(1, 'Enter your current password'), newPassword: passwordSchema })
  .refine((v) => v.currentPassword !== v.newPassword, {
    path: ['newPassword'],
    message: 'Choose a password different from your current one',
  });
export type ChangePasswordInput = z.input<typeof changePasswordSchema>;

export const profileSchema = z.object({
  displayName: displayNameSchema,
  defaultCurrency: currencySchema,
  timezone: timezoneSchema,
  budgetingMode: budgetingModeSchema,
});
export type ProfileInput = z.input<typeof profileSchema>;

export const deleteAccountSchema = z.object({
  password: z.string().min(1, 'Enter your password to confirm'),
  confirmation: z.literal('DELETE', { message: 'Type DELETE to confirm' }),
});

/** For accounts that sign in only with Google or Apple: there's no password to check. */
export const deleteAccountWithoutPasswordSchema = z.object({
  confirmation: z.literal('DELETE', { message: 'Type DELETE to confirm' }),
});
export type DeleteAccountInput = z.input<typeof deleteAccountSchema>;

// ---- Milestone 2: personal budgeting ----------------------------------------------------------

const MAX_AMOUNT_CENTS = 999_999_999_999n; // 9,999,999,999.99, matches the API

const isoDate = z.string().regex(/^\d{4}-\d{2}-\d{2}$/, 'Choose a date');
const optionalId = z.string().uuid().optional().or(z.literal('').transform(() => undefined));
const optionalText = (max: number, message: string) => z.string().trim().max(max, message).optional();

function amountWithin(value: string): boolean {
  const v = value.trim().replace('-', '');
  if (!isValidAmount(v)) return false;
  const [whole = '0', fraction = ''] = v.split('.');
  return BigInt(whole) * 100n + BigInt(fraction.padEnd(2, '0')) <= MAX_AMOUNT_CENTS;
}

/** Positive amount as typed by a person: "12", "12.5", "$1,234.50" are accepted and normalized. */
export const amountInputSchema = z
  .string()
  .trim()
  .min(1, 'Enter an amount')
  .transform((v) => v.replace(/[$\s,]/g, ''))
  .pipe(positiveMoneyAmountSchema)
  .refine(amountWithin, 'That amount is too large');

/** Signed balance (credit cards may be negative). */
export const balanceInputSchema = z
  .string()
  .trim()
  .min(1, 'Enter the current balance')
  .transform((v) => v.replace(/[$\s,]/g, ''))
  .pipe(moneyAmountSchema)
  .refine(amountWithin, 'That amount is too large');

/** Select inputs give "" for "not chosen": treat that as undefined before coercing to a number. */
const optionalInt = (min: number, max: number) =>
  z.preprocess(
    (v) => (v === '' || v === null ? undefined : v),
    z.coerce.number().int().min(min).max(max).optional(),
  );

export const scheduleSchema = z
  .object({
    frequency: z.enum(FREQUENCIES),
    interval: optionalInt(1, 12),
    startDate: isoDate,
    dayOfMonth: optionalInt(1, 31),
    secondDayOfMonth: optionalInt(1, 31),
    endDate: isoDate.optional().or(z.literal('').transform(() => undefined)),
  })
  .refine((s) => !s.endDate || s.endDate >= s.startDate, {
    message: 'End date must be on or after the start date',
    path: ['endDate'],
  })
  .refine(
    (s) => s.frequency !== 'TWICE_MONTHLY' || (s.secondDayOfMonth ?? 31) > (s.dayOfMonth ?? 15),
    { message: 'The second day must be after the first', path: ['secondDayOfMonth'] },
  );
export type ScheduleInput = z.input<typeof scheduleSchema>;

export const transactionSchema = z
  .object({
    amount: amountInputSchema,
    description: z.string().trim().min(1, 'Add a short description').max(200, 'Keep it under 200 characters'),
    direction: z.enum(TRANSACTION_DIRECTIONS).default('DEBIT'),
    transactionDate: isoDate,
    accountId: optionalId,
    transferAccountId: optionalId,
    categoryId: optionalId,
    paymentMethod: z.enum(PAYMENT_METHODS).optional().or(z.literal('').transform(() => undefined)),
    notes: optionalText(1000, 'Keep notes under 1000 characters'),
  })
  .refine((t) => t.direction !== 'TRANSFER' || (t.accountId && t.transferAccountId), {
    message: 'Choose both accounts for a transfer',
    path: ['transferAccountId'],
  })
  .refine((t) => t.direction !== 'TRANSFER' || t.accountId !== t.transferAccountId, {
    message: 'Choose two different accounts',
    path: ['transferAccountId'],
  });
export type TransactionInput = z.input<typeof transactionSchema>;
export type TransactionValues = z.output<typeof transactionSchema>;

/** Quick add: just amount and description; everything else defaults on the server. */
export const quickAddSchema = z.object({
  amount: amountInputSchema,
  description: z.string().trim().min(1, 'What was it for?').max(200, 'Keep it under 200 characters'),
  categoryId: optionalId,
  accountId: optionalId,
});
export type QuickAddInput = z.input<typeof quickAddSchema>;

export const accountSchema = z.object({
  name: z.string().trim().min(1, 'Name this account').max(80, 'Keep it under 80 characters'),
  type: z.enum(ACCOUNT_TYPES),
  currency: currencySchema,
  institutionName: optionalText(80, 'Keep it under 80 characters'),
  mask: z
    .string()
    .trim()
    .regex(/^(\d{4})?$/, 'Enter only the last 4 digits')
    .optional(),
  currentBalance: balanceInputSchema,
  includeInAvailable: z.boolean(),
});
export type AccountInput = z.input<typeof accountSchema>;

export const categorySchema = z.object({
  name: z.string().trim().min(1, 'Name this category').max(60, 'Keep it under 60 characters'),
  kind: z.enum(CATEGORY_KINDS),
  color: z.string().regex(/^#[0-9A-Fa-f]{6}$/).optional(),
});
export type CategoryInput = z.input<typeof categorySchema>;

export const incomeSourceSchema = z.object({
  name: z.string().trim().min(1, 'Name this income').max(80, 'Keep it under 80 characters'),
  type: z.enum(INCOME_TYPES),
  amount: amountInputSchema,
  amountBasis: z.enum(['NET', 'GROSS']),
  accountId: optionalId,
  categoryId: optionalId,
  schedule: scheduleSchema,
  notes: optionalText(1000, 'Keep notes under 1000 characters'),
});
export type IncomeSourceInput = z.input<typeof incomeSourceSchema>;

export const billSchema = z.object({
  name: z.string().trim().min(1, 'Name this bill').max(80, 'Keep it under 80 characters'),
  amount: amountInputSchema,
  categoryId: optionalId,
  accountId: optionalId,
  schedule: scheduleSchema,
  autopay: z.boolean(),
  reminderDaysBefore: z.coerce.number().int().min(0, 'Use 0 to 30 days').max(30, 'Use 0 to 30 days'),
  notes: optionalText(1000, 'Keep notes under 1000 characters'),
});
export type BillInput = z.input<typeof billSchema>;

export const paymentSchema = z.object({
  amount: amountInputSchema,
  date: isoDate,
  accountId: optionalId,
  recordTransaction: z.boolean(),
});
export type PaymentInput = z.input<typeof paymentSchema>;

// ---- Milestone 3: households, budgets, goals -----------------------------------------------

export const ownershipSchema = z.enum(['PRIVATE', 'SHARED']);

export const householdNameSchema = z.object({
  name: z.string().trim().min(1, 'Name your household').max(80, 'Keep it under 80 characters'),
});
export type HouseholdNameInput = z.input<typeof householdNameSchema>;

export const inviteSchema = z.object({ email: emailSchema });
export type InviteInput = z.input<typeof inviteSchema>;

export const budgetSchema = z.object({
  scope: z.enum(['PERSONAL', 'HOUSEHOLD']),
  categoryId: optionalId,
  amount: amountInputSchema,
  warnAtPercent: z.coerce.number().int().min(1, 'Use 1 to 100').max(100, 'Use 1 to 100'),
});
export type BudgetInput = z.input<typeof budgetSchema>;

/** Optional positive amount: "" means not set. */
const optionalAmount = z.preprocess(
  (v) => (typeof v === 'string' && v.trim() === '' ? undefined : v),
  amountInputSchema.optional(),
);

export const goalSchema = z.object({
  scope: z.enum(['PERSONAL', 'HOUSEHOLD']),
  name: z.string().trim().min(1, 'Name this goal').max(80, 'Keep it under 80 characters'),
  targetAmount: amountInputSchema,
  targetDate: z.preprocess((v) => (v === '' ? undefined : v), isoDate.optional()),
  plannedMonthlyContribution: optionalAmount,
});
export type GoalInput = z.input<typeof goalSchema>;

export const goalContributionSchema = z.object({
  amount: amountInputSchema,
  withdrawal: z.boolean(),
  note: optionalText(200, 'Keep it under 200 characters'),
});
export type GoalContributionInput = z.input<typeof goalContributionSchema>;

// ---- Bank connections (Phase 4) ------------------------------------------------------------------

/** The consent step before connecting a bank. Consent must be given explicitly every time. */
export const bankConsentSchema = z.object({
  consent: z.literal(true, { error: 'Please agree to share your account data to connect a bank' }),
});
export type BankConsentInput = z.input<typeof bankConsentSchema>;

/** Disconnecting: whether to also remove transactions that came from the bank. */
export const bankDisconnectSchema = z.object({ deleteImported: z.boolean() });
export type BankDisconnectInput = z.input<typeof bankDisconnectSchema>;

const quietTime = z
  .string()
  .regex(/^([01]\d|2[0-3]):[0-5]\d$/, { error: 'Use a time like 22:00' })
  .or(z.literal(''));

/** Reminder settings. Quiet hours: both times or neither. */
export const notificationSettingsSchema = z
  .object({
    billLeadDays: z.coerce
      .number({ error: 'Choose how many days ahead' })
      .int()
      .min(0, { error: 'Choose 0 to 14 days' })
      .max(14, { error: 'Choose 0 to 14 days' }),
    quietHoursEnabled: z.boolean(),
    quietStart: quietTime,
    quietEnd: quietTime,
  })
  .superRefine((v, ctx) => {
    if (v.quietHoursEnabled) {
      if (!v.quietStart) ctx.addIssue({ code: 'custom', path: ['quietStart'], message: 'Choose when quiet hours start' });
      if (!v.quietEnd) ctx.addIssue({ code: 'custom', path: ['quietEnd'], message: 'Choose when quiet hours end' });
      if (v.quietStart && v.quietStart === v.quietEnd)
        ctx.addIssue({ code: 'custom', path: ['quietEnd'], message: 'Start and end need to be different times' });
    }
  });
export type NotificationSettingsInput = z.input<typeof notificationSettingsSchema>;

/** Flattens a ZodError into { field: firstMessage }. Handy for React Native forms and tests. */
export function fieldErrors(error: z.ZodError): Record<string, string> {
  const out: Record<string, string> = {};
  for (const issue of error.issues) {
    const key = issue.path.join('.') || '_';
    out[key] ??= issue.message;
  }
  return out;
}

export { z };
