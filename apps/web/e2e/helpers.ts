import { expect, type Page } from '@playwright/test';

/** Registers a fresh test user (CAD, America/Halifax) and skips the optional onboarding steps. */
export async function registerAndOnboard(page: Page, prefix: string) {
  const email = `e2e-${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 8)}@example.com`;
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
  await page.getByRole('button', { name: 'Continue' }).click();
  await page.getByRole('button', { name: 'Skip for now' }).click(); // account
  await page.getByRole('button', { name: 'Skip for now' }).click(); // income
  await page.getByRole('button', { name: 'Skip and go to my dashboard' }).click(); // bills
  await expect(page).toHaveURL(/\/dashboard$/);
  return email;
}
