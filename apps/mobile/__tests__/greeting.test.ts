import { greeting } from '@/lib/greeting';

describe('greeting', () => {
  it('uses the profile timezone', () => {
    const instant = new Date('2026-12-20T13:30:00Z');
    expect(greeting('America/Halifax', instant)).toBe('Good morning');
    expect(greeting('America/Vancouver', instant)).toBe('Good morning');
    expect(greeting('Asia/Tokyo', instant)).toBe('Good evening');
  });
});
