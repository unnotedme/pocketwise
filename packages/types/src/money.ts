/**
 * Money helpers. Amounts travel as decimal strings ("12.34") and are computed as integer cents.
 * Never do arithmetic on floating-point amounts.
 */

export interface Money {
  amount: string;
  currency: string;
}

const AMOUNT_RE = /^-?\d{1,17}(\.\d{1,2})?$/;

export function isValidAmount(value: string): boolean {
  return AMOUNT_RE.test(value.trim());
}

/** "12.3" → 1230n. Throws on invalid input. */
export function toCents(amount: string): bigint {
  const value = amount.trim();
  if (!AMOUNT_RE.test(value)) {
    throw new Error(`Invalid amount: ${amount}`);
  }
  const negative = value.startsWith('-');
  const [whole = '0', fraction = ''] = value.replace('-', '').split('.');
  const cents = BigInt(whole) * 100n + BigInt(fraction.padEnd(2, '0'));
  return negative ? -cents : cents;
}

/** 1230n → "12.30". */
export function fromCents(cents: bigint): string {
  const negative = cents < 0n;
  const abs = negative ? -cents : cents;
  const whole = abs / 100n;
  const fraction = (abs % 100n).toString().padStart(2, '0');
  return `${negative ? '-' : ''}${whole}.${fraction}`;
}

export function addAmounts(...amounts: string[]): string {
  return fromCents(amounts.reduce((sum, a) => sum + toCents(a), 0n));
}

export function subtractAmounts(a: string, b: string): string {
  return fromCents(toCents(a) - toCents(b));
}

/**
 * Formats an amount for display. Conversion to a JS number happens only here, for rendering,
 * and is exact for any realistic household amount (< 2^53 cents).
 */
export function formatMoney(amount: string, currency: string, locale = 'en-CA'): string {
  const cents = toCents(amount);
  return new Intl.NumberFormat(locale, { style: 'currency', currency }).format(Number(cents) / 100);
}
