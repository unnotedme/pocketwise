import { expect, test, type Page } from '@playwright/test';
import { registerAndOnboard } from './helpers';

/** Opens the dashboard and reloads as soon as the session refresh is on the wire, so its response is thrown away. */
async function openAndInterrupt(page: Page) {
  const refreshSent = page.waitForRequest('**/api/v1/auth/refresh');
  await page.goto('/dashboard', { waitUntil: 'commit' });
  await refreshSent;
  await page.reload();
}

async function expectSignedIn(page: Page) {
  await expect(page.getByRole('heading', { level: 1 })).toContainText('Sam');
  await expect(page).toHaveURL(/\/dashboard$/);
}

test('reloading before the page has finished loading keeps you signed in', async ({ page }) => {
  await registerAndOnboard(page, 'reload');
  for (let i = 0; i < 6; i++) {
    await openAndInterrupt(page);
    await expectSignedIn(page);
  }
});

test('two tabs opened at the same time both stay signed in', async ({ page, context }) => {
  await registerAndOnboard(page, 'tabs');
  const other = await context.newPage();
  for (let i = 0; i < 3; i++) {
    await Promise.all([page.goto('/dashboard'), other.goto('/dashboard')]);
    await Promise.all([expectSignedIn(page), expectSignedIn(other)]);
  }
});
