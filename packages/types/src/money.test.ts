import { describe, expect, it } from 'vitest';
import { addAmounts, formatMoney, fromCents, isValidAmount, subtractAmounts, toCents } from './money';

describe('money helpers', () => {
  it('converts to and from cents without float drift', () => {
    expect(toCents('12.3')).toBe(1230n);
    expect(toCents('0.07')).toBe(7n);
    expect(toCents('-5.5')).toBe(-550n);
    expect(fromCents(1230n)).toBe('12.30');
    expect(fromCents(-7n)).toBe('-0.07');
  });

  it('adds ten dimes to exactly one dollar', () => {
    expect(addAmounts(...Array.from({ length: 10 }, () => '0.10'))).toBe('1.00');
  });

  it('subtracts', () => {
    expect(subtractAmounts('100.00', '33.33')).toBe('66.67');
    expect(subtractAmounts('10', '12.5')).toBe('-2.50');
  });

  it('rejects malformed amounts', () => {
    for (const bad of ['1e5', '12.345', 'abc', '', '1,000', '--1']) {
      expect(isValidAmount(bad)).toBe(false);
      expect(() => toCents(bad)).toThrow();
    }
  });

  it('formats CAD for Canadian English', () => {
    expect(formatMoney('1234.5', 'CAD', 'en-CA')).toBe('$1,234.50');
  });
});
