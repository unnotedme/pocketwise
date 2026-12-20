/** Time-of-day greeting in the user's timezone (not the device's). */
export function greeting(timezone: string, now: Date = new Date()): string {
  const hour = Number(new Intl.DateTimeFormat('en-CA', { hour: 'numeric', hourCycle: 'h23', timeZone: timezone }).format(now));
  if (hour < 5) return 'Good evening';
  if (hour < 12) return 'Good morning';
  if (hour < 18) return 'Good afternoon';
  return 'Good evening';
}
