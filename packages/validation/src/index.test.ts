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
