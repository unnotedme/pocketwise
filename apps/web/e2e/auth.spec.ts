import { expect, test } from '@playwright/test';

/** Requires the full local stack (see playwright.config.ts). */
test('sign up, complete onboarding, see dashboard, sign out and back in', async ({ page }) => {
  const email = `e2e-${Date.now()}-${Math.random().toString(36).slice(2, 8)}@example.com`;
  const password = 'e2e-long-passphrase';

  await page.goto('/register');
  await page.getByLabel('What should we call you?').fill('Robin');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('checkbox').check();
  await page.getByRole('button', { name: 'Create account' }).click();

  await expect(page.getByRole('heading', { name: /Welcome to Pocketwise, Robin/ })).toBeVisible();
  await page.getByRole('button', { name: "Let's go" }).click();
  await page.getByRole('button', { name: 'Continue' }).click(); // profile
  await page.getByLabel('Default currency').selectOption('CAD');
  await page.getByRole('button', { name: 'Continue' }).click(); // currency
  await page.getByLabel('Timezone').selectOption('America/Halifax');
  await page.getByRole('button', { name: 'Continue' }).click(); // timezone
  await page.getByText('Me and my household').click();
  await page.getByRole('button', { name: 'Continue' }).click(); // budgeting style (saves preferences)
  await page.getByRole('button', { name: 'Skip for now' }).click(); // account
  await page.getByRole('button', { name: 'Skip for now' }).click(); // income
  await page.getByRole('button', { name: 'Skip and go to my dashboard' }).click(); // bills

  await expect(page).toHaveURL(/\/dashboard$/);
  await expect(page.getByRole('heading', { level: 1 })).toContainText('Robin');
  await expect(page.getByText('Please confirm your email')).toBeVisible();

  // Session survives a reload (refresh cookie → new access token).
  await page.reload();
  await expect(page.getByRole('heading', { level: 1 })).toContainText('Robin');

  const menu = page.getByRole('button', { name: 'Open menu' });
  if (await menu.isVisible()) await menu.click();
  await page.getByRole('button', { name: 'Sign out' }).first().click();
  // Wait for sign-out to finish (the app redirects to /login), then confirm the dashboard stays protected.
  await expect(page).toHaveURL(/\/login/);
  await page.goto('/dashboard');
  await expect(page).toHaveURL(/\/login/);

  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page).toHaveURL(/\/dashboard/);
});
