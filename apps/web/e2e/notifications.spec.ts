import { expect, test } from '@playwright/test';

/**
 * Phase 5 against the live stack (dev profile: reminders are checked every 30 s). A bill due tomorrow
 * produces one calm reminder in the app; it can be read, and notification settings can be saved.
 */
function halifaxDate(offsetDays: number): string {
  const now = new Date(Date.now() + offsetDays * 86_400_000);
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Halifax' }).format(now);
}

test('a bill due tomorrow becomes a reminder, and settings can be changed', async ({ page, isMobile }) => {
  test.skip(isMobile, 'Runs once, on desktop.');
  test.setTimeout(150_000);
  const email = `e2e-notify-${Date.now()}-${Math.random().toString(36).slice(2, 8)}@example.com`;
  await page.goto('/register');
  await page.getByLabel('What should we call you?').fill('Sam');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill('e2e-long-passphrase');
  await page.getByRole('checkbox').check();
  await page.getByRole('button', { name: 'Create account' }).click();
  await page.getByRole('button', { name: "Let's go" }).click();
  await page.getByRole('button', { name: 'Continue' }).click();
  await page.getByLabel('Default currency').selectOption('CAD');
  await page.getByRole('button', { name: 'Continue' }).click();
  await page.getByLabel('Timezone').selectOption('America/Halifax');
  await page.getByRole('button', { name: 'Continue' }).click();
  await page.getByRole('button', { name: 'Continue' }).click(); // budgeting style
  await page.getByRole('button', { name: 'Skip for now' }).click(); // account
  await page.getByRole('button', { name: 'Skip for now' }).click(); // income
  await page.getByLabel('Bill name').fill('Hydro');
  await page.getByLabel('Amount').fill('84.12');
  await page.getByLabel('Next due date').fill(halifaxDate(1));
  await page.getByRole('button', { name: 'Add bill' }).click();
  await expect(page.getByText(/Added Hydro/)).toBeVisible();
  await page.getByRole('button', { name: 'Go to my dashboard' }).click();
  await expect(page).toHaveURL(/\/dashboard$/);

  // The scheduler picks the new user up within about 30 s.
  // Let the page finish restoring the session before reloading: interrupting that signs you out
  // (known issue, see PROJECT_STATUS.md), which is not what this test is about.
  await page.goto('/notifications');
  await expect(page.getByRole('heading', { name: 'Notifications', level: 1 })).toBeVisible();
  await expect(async () => {
    await page.reload();
    await expect(page.getByRole('listitem').filter({ hasText: 'Unread: Hydro is due tomorrow' })).toBeVisible({ timeout: 2_000 });
  }).toPass({ timeout: 90_000, intervals: [3_000] });
  await expect(page.getByText(/\$84\.12 due/)).toBeVisible();
  await expect(page.getByRole('link', { name: /Notifications, 1 unread/ }).first()).toBeVisible();

  await page.getByRole('button', { name: 'Mark all as read' }).click();
  await expect(page.getByRole('link', { name: 'Notifications', exact: true }).first()).toBeVisible();

  // Settings: email can't be chosen until the address is confirmed; lead days save.
  await page.getByRole('link', { name: 'Choose which reminders you get' }).click();
  await expect(page.getByText('Confirm your email address to get reminders by email.')).toBeVisible();
  await page.getByLabel('Remind me about bills').fill('5');
  await page.getByRole('button', { name: 'Save notification settings' }).click();
  await expect(page.getByText('Your notification settings were saved.')).toBeVisible();
  await page.reload();
  await expect(page.getByLabel('Remind me about bills')).toHaveValue('5');
});
