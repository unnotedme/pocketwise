/**
 * Shared Zod schemas for web and mobile forms. Rules mirror the API's Bean Validation
 * (the server remains the authority; these exist for fast, friendly feedback).
 */
import { BUDGETING_MODES, isValidAmount } from '@pocketwise/types';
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
export type DeleteAccountInput = z.input<typeof deleteAccountSchema>;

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
