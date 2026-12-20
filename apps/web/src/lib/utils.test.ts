import { describe, expect, it } from 'vitest';
import { greeting } from './utils';

describe('greeting', () => {
  // 2026-12-20T13:30Z is 09:30 in Halifax (UTC-4) but 05:30 in Vancouver (UTC-8).
  const instant = new Date('2026-12-20T13:30:00Z');

  it("uses the user's timezone, not the browser's", () => {
    expect(greeting('America/Halifax', instant)).toBe('Good morning');
    expect(greeting('Asia/Tokyo', instant)).toBe('Good evening'); // 22:30
    expect(greeting('Europe/Paris', instant)).toBe('Good afternoon'); // 14:30
  });

  it('handles Newfoundland half-hour offset', () => {
    // 15:00Z → 11:30 in St. John's (UTC-3:30)
    expect(greeting('America/St_Johns', new Date('2026-12-20T15:00:00Z'))).toBe('Good morning');
  });
});
