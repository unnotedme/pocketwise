import { describe, expect, it } from 'vitest';
import {
  addDays,
  addMonths,
  daysBetween,
  describeSchedule,
  endOfMonth,
  monthGrid,
  relativeDay,
  todayIn,
} from './dates';

describe('calendar dates', () => {
  it('adds days across month, year and DST boundaries', () => {
    expect(addDays('2026-01-31', 1)).toBe('2026-02-01');
    expect(addDays('2026-12-31', 1)).toBe('2027-01-01');
    expect(addDays('2026-03-07', 2)).toBe('2026-03-09'); // DST starts 2026-03-08 in Canada
    expect(daysBetween('2026-03-01', '2026-04-01')).toBe(31);
  });

  it('clamps months to their last day', () => {
    expect(addMonths('2026-01-31', 1)).toBe('2026-02-28');
    expect(addMonths('2028-01-31', 1)).toBe('2028-02-29');
    expect(endOfMonth('2026-02-10')).toBe('2026-02-28');
  });

  it('builds Sunday-first month grids', () => {
    const grid = monthGrid('2026-02-15');
    expect(grid[0]![0]).toBe('2026-02-01'); // Feb 1 2026 is a Sunday
    expect(grid).toHaveLength(4);
    expect(monthGrid('2026-08-01')).toHaveLength(6);
  });

  it("uses the user's timezone for today, not the device's", () => {
    const instant = new Date('2026-12-21T02:30:00Z');
    expect(todayIn('America/Halifax', instant)).toBe('2026-12-20');
    expect(todayIn('Europe/London', instant)).toBe('2026-12-21');
  });

  it('describes relative days', () => {
    expect(relativeDay('2026-12-20', '2026-12-20')).toBe('Today');
    expect(relativeDay('2026-12-21', '2026-12-20')).toBe('Tomorrow');
    expect(relativeDay('2026-12-24', '2026-12-20')).toBe('in 4 days');
    expect(relativeDay('2026-12-17', '2026-12-20')).toBe('3 days ago');
  });
});

describe('describeSchedule', () => {
  it('reads naturally', () => {
    expect(describeSchedule({ frequency: 'BIWEEKLY', startDate: '2026-01-02' })).toBe('Every 2 weeks on Friday');
    expect(describeSchedule({ frequency: 'MONTHLY', startDate: '2026-01-31' })).toBe('Monthly on the last day');
    expect(describeSchedule({ frequency: 'MONTHLY', startDate: '2026-01-02' })).toBe('Monthly on the 2nd');
    expect(describeSchedule({ frequency: 'TWICE_MONTHLY', startDate: '2026-01-01' })).toBe(
      'Twice a month on the 15th and last day',
    );
    expect(describeSchedule({ frequency: 'QUARTERLY', startDate: '2026-01-11' })).toBe('Every 3 months on the 11th');
    expect(describeSchedule({ frequency: 'IRREGULAR', startDate: '2026-01-01' })).toBe('No fixed schedule');
  });
});

describe('relativeTime', () => {
  it('reads calmly', async () => {
    const { relativeTime } = await import('./notifications');
    const now = Date.parse('2026-12-20T12:00:00Z');
    expect(relativeTime('2026-12-20T11:59:50Z', now)).toBe('Just now');
    expect(relativeTime('2026-12-20T11:59:00Z', now)).toBe('1 minute ago');
    expect(relativeTime('2026-12-20T09:00:00Z', now)).toBe('3 hours ago');
    expect(relativeTime('2026-12-18T12:00:00Z', now)).toBe('2 days ago');
  });
});

describe('report months', () => {
  it('labels and steps back across years', async () => {
    const { monthLabel, previousMonth } = await import('./reports');
    expect(monthLabel('2026-12')).toBe('Dec');
    expect(monthLabel('2026-01', 'en-CA', true)).toBe('Jan 2026');
    expect(previousMonth('2026-01')).toBe('2025-12');
    expect(previousMonth('2026-12')).toBe('2026-11');
  });
});

describe('relativeDayInSentence', () => {
  it('lowercases relative words but keeps month names capitalised', async () => {
    const { relativeDayInSentence } = await import('./dates');
    expect(relativeDayInSentence('2026-12-22', '2026-12-21')).toBe('tomorrow');
    expect(relativeDayInSentence('2027-01-18', '2026-12-21')).toMatch(/^Jan/);
    expect(relativeDayInSentence('2026-12-24', '2026-12-21')).toBe('in 3 days');
  });
});
