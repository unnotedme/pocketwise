import { expect, test } from '@playwright/test';

test('links with a token never leak it, and Google sign-in can see our origin', async ({ request }) => {
  for (const path of ['/verify-email?token=x', '/reset-password?token=x']) {
    expect((await request.get(path)).headers()['referrer-policy']).toBe('no-referrer');
  }
  for (const path of ['/login', '/register']) {
    // Production builds send only the origin; the dev server needs the looser value for Google on http://localhost.
    expect((await request.get(path)).headers()['referrer-policy']).toMatch(
      /^(strict-origin-when-cross-origin|no-referrer-when-downgrade)$/,
    );
  }
});
