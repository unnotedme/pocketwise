import { describe, expect, it } from 'vitest';
import {
  changePasswordSchema,
  deleteAccountSchema,
  fieldErrors,
  loginSchema,
  positiveMoneyAmountSchema,
  profileSchema,
  registerSchema,
  resetPasswordSchema,
} from './index';

describe('registerSchema', () => {
  const valid = { displayName: 'Sam', email: '  Sam@Example.COM ', password: 'a-long-passphrase', acceptTerms: true };

  it('accepts valid input and normalizes email', () => {
    const result = registerSchema.parse(valid);
    expect(result.email).toBe('sam@example.com');
  });

  it('requires accepted terms, a valid email and a 10+ char password', () => {
    const result = registerSchema.safeParse({ ...valid, email: 'nope', password: 'short', acceptTerms: false });
    expect(result.success).toBe(false);
    if (!result.success) {
      const errors = fieldErrors(result.error);
      expect(Object.keys(errors).sort()).toEqual(['acceptTerms', 'email', 'password']);
      expect(errors.password).toMatch(/at least 10/);
    }
  });

  it('rejects whitespace-only passwords', () => {
    expect(registerSchema.safeParse({ ...valid, password: ' '.repeat(12) }).success).toBe(false);
  });
});

describe('other auth schemas', () => {
  it('login needs both fields', () => {
    expect(loginSchema.safeParse({ email: 'a@b.co', password: '' }).success).toBe(false);
  });

  it('reset password must match confirmation', () => {
    const r = resetPasswordSchema.safeParse({ newPassword: 'a-long-passphrase', confirmPassword: 'different-one!' });
    expect(r.success).toBe(false);
    if (!r.success) expect(fieldErrors(r.error).confirmPassword).toBe('Passwords do not match');
  });

  it('change password must differ from current', () => {
    expect(changePasswordSchema.safeParse({ currentPassword: 'same-password-1', newPassword: 'same-password-1' }).success).toBe(false);
  });

  it('delete account requires typing DELETE', () => {
    expect(deleteAccountSchema.safeParse({ password: 'x', confirmation: 'delete' }).success).toBe(false);
    expect(deleteAccountSchema.safeParse({ password: 'x', confirmation: 'DELETE' }).success).toBe(true);
  });
});

describe('profileSchema', () => {
  it('accepts Canadian defaults', () => {
    expect(
      profileSchema.safeParse({ displayName: 'Sam', defaultCurrency: 'CAD', timezone: 'America/Halifax', budgetingMode: 'PERSONAL' }).success,
    ).toBe(true);
  });

  it('rejects unsupported currencies and offset-style timezones', () => {
    const r = profileSchema.safeParse({ displayName: 'Sam', defaultCurrency: 'XYZ', timezone: 'UTC+3', budgetingMode: 'PERSONAL' });
    expect(r.success).toBe(false);
    if (!r.success) expect(Object.keys(fieldErrors(r.error)).sort()).toEqual(['defaultCurrency', 'timezone']);
  });
});

describe('money amounts', () => {
  it.each(['12', '12.3', '12.34', '0.01'])('accepts %s', (v) => {
    expect(positiveMoneyAmountSchema.safeParse(v).success).toBe(true);
  });
  it.each(['0', '0.00', '-5', '12.345', '1e3', 'ten'])('rejects %s', (v) => {
    expect(positiveMoneyAmountSchema.safeParse(v).success).toBe(false);
  });
});

describe('budgeting schemas', () => {
  it('normalizes typed amounts and rejects unsafe ones', async () => {
    const { amountInputSchema, balanceInputSchema } = await import('./index');
    expect(amountInputSchema.parse(' $1,234.5 ')).toBe('1234.5');
    for (const bad of ['', '0', '0.00', '-3', '1.234', '1e3', 'abc', '10000000000.00']) {
      expect(amountInputSchema.safeParse(bad).success, bad).toBe(false);
    }
    expect(balanceInputSchema.parse('-300')).toBe('-300');
  });

  it('quick add needs only amount and description', async () => {
    const { quickAddSchema } = await import('./index');
    expect(quickAddSchema.safeParse({ amount: '4.50', description: 'Coffee' }).success).toBe(true);
    expect(quickAddSchema.safeParse({ amount: '4.50', description: '  ' }).success).toBe(false);
  });

  it('transfers need two different accounts', async () => {
    const { transactionSchema } = await import('./index');
    const a = '11111111-1111-4111-8111-111111111111';
    const base = { amount: '10', description: 'Move', direction: 'TRANSFER', transactionDate: '2026-12-20' } as const;
    expect(transactionSchema.safeParse({ ...base, accountId: a }).success).toBe(false);
    expect(transactionSchema.safeParse({ ...base, accountId: a, transferAccountId: a }).success).toBe(false);
    expect(
      transactionSchema.safeParse({ ...base, accountId: a, transferAccountId: '22222222-2222-4222-8222-222222222222' })
        .success,
    ).toBe(true);
  });

  it('validates schedules like the API', async () => {
    const { scheduleSchema } = await import('./index');
    expect(scheduleSchema.safeParse({ frequency: 'MONTHLY', startDate: '2026-01-31' }).success).toBe(true);
    expect(scheduleSchema.parse({ frequency: 'MONTHLY', startDate: '2026-01-31', dayOfMonth: '' }).dayOfMonth).toBeUndefined();
    expect(scheduleSchema.parse({ frequency: 'MONTHLY', startDate: '2026-01-31', dayOfMonth: '15' }).dayOfMonth).toBe(15);
    expect(
      scheduleSchema.safeParse({ frequency: 'TWICE_MONTHLY', startDate: '2026-01-01', dayOfMonth: 20, secondDayOfMonth: 5 })
        .success,
    ).toBe(false);
    expect(
      scheduleSchema.safeParse({ frequency: 'WEEKLY', startDate: '2026-02-01', endDate: '2026-01-01' }).success,
    ).toBe(false);
  });

  it('accepts only the last four digits of an account number', async () => {
    const { accountSchema } = await import('./index');
    const base = { name: 'Main', type: 'CHEQUING', currency: 'CAD', currentBalance: '10', includeInAvailable: true } as const;
    expect(accountSchema.safeParse({ ...base, mask: '1234' }).success).toBe(true);
    expect(accountSchema.safeParse({ ...base, mask: '4111111111111111' }).success).toBe(false);
  });
});

describe('bank connection schemas', () => {
  it('requires explicit consent', async () => {
    const { bankConsentSchema } = await import('./index');
    expect(bankConsentSchema.safeParse({ consent: true }).success).toBe(true);
    const no = bankConsentSchema.safeParse({ consent: false });
    expect(no.success).toBe(false);
    if (!no.success) expect(no.error.issues[0]?.message).toMatch(/agree to share/);
    expect(bankConsentSchema.safeParse({}).success).toBe(false);
  });
});

describe('notificationSettingsSchema', () => {
  it('accepts settings with or without quiet hours', async () => {
    const { notificationSettingsSchema } = await import('./index');
    expect(
      notificationSettingsSchema.safeParse({ billLeadDays: '3', quietHoursEnabled: true, quietStart: '22:00', quietEnd: '07:00' })
        .success,
    ).toBe(true);
    expect(
      notificationSettingsSchema.safeParse({ billLeadDays: 0, quietHoursEnabled: false, quietStart: '', quietEnd: '' }).success,
    ).toBe(true);
  });

  it('rejects out-of-range lead days and incomplete quiet hours', async () => {
    const { notificationSettingsSchema, fieldErrors } = await import('./index');
    const r = notificationSettingsSchema.safeParse({ billLeadDays: 15, quietHoursEnabled: true, quietStart: '22:00', quietEnd: '' });
    expect(r.success).toBe(false);
    if (!r.success) expect(fieldErrors(r.error)).toMatchObject({ billLeadDays: 'Choose 0 to 14 days', quietEnd: 'Choose when quiet hours end' });
    const same = notificationSettingsSchema.safeParse({ billLeadDays: 3, quietHoursEnabled: true, quietStart: '22:00', quietEnd: '22:00' });
    expect(same.success).toBe(false);
  });
});

describe('deviceTimezone', () => {
  it('keeps a region timezone the server accepts', async () => {
    const { deviceTimezone } = await import('./index');
    expect(deviceTimezone('America/Toronto')).toBe('America/Toronto');
    expect(deviceTimezone('America/Argentina/Buenos_Aires')).toBe('America/Argentina/Buenos_Aires');
  });
  it('falls back to the default for UTC-only or missing zones', async () => {
    const { deviceTimezone, DEFAULT_TIMEZONE } = await import('./index');
    for (const zone of ['UTC', 'Etc/UTC', 'Etc/GMT+5', 'GMT', '', null]) expect(deviceTimezone(zone)).toBe(DEFAULT_TIMEZONE);
  });
});
