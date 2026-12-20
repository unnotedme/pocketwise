import { expect, test, type Page } from '@playwright/test';

/**
 * Phase 2 happy path against the live stack: onboarding with an account, income and a bill, then
 * the available-to-spend arithmetic, quick add and paying a bill.
 */

/** ISO date in America/Halifax, offset by `days` (matches the user's timezone chosen below). */
function halifaxDate(days: number): string {
  const today = new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Halifax' }).format(new Date());
  const d = new Date(`${today}T12:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

async function register(page: Page) {
  const email = `e2e-b-${Date.now()}-${Math.random().toString(36).slice(2, 8)}@example.com`;
  await page.goto('/register');
  await page.getByLabel('What should we call you?').fill('Jordan');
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
}

test('set up money basics and see an honest available-to-spend', async ({ page }) => {
  await register(page);

  // Step 6: account
  await expect(page.getByRole('heading', { name: 'Add your everyday account' })).toBeVisible();
  await page.getByLabel('Account name').fill('Everyday chequing');
  await page.getByLabel('Current balance').fill('1,000');
  await page.getByRole('button', { name: 'Add account' }).click();

  // Step 7: income — next payday in 5 days
  await expect(page.getByRole('heading', { name: 'When do you get paid?' })).toBeVisible();
  await page.getByLabel('Name').fill('Paycheque');
  await page.getByLabel('Usual amount').fill('1500');
  await page.getByLabel('How often').selectOption('BIWEEKLY');
  await page.getByLabel('Next payday').fill(halifaxDate(5));
  await page.getByRole('button', { name: 'Save and continue' }).click();

  // Step 8: a bill due before payday
  await expect(page.getByRole('heading', { name: 'Add your regular bills' })).toBeVisible();
  await page.getByLabel('Bill name').fill('Rent');
  await page.getByLabel('Amount').fill('300');
  await page.getByLabel('Next due date').fill(halifaxDate(2));
  await page.getByRole('button', { name: 'Add bill' }).click();
  await expect(page.getByText(/Added Rent/)).toBeVisible();
  await page.getByRole('button', { name: 'Go to my dashboard' }).click();

  // Balance 1000 − rent 300 due before payday = 700. Expected pay is not counted.
  await expect(page).toHaveURL(/\/dashboard$/);
  const card = page.locator('section, div').filter({ has: page.getByRole('heading', { name: 'Available to spend' }) }).first();
  await expect(card.getByText('$700.00').first()).toBeVisible();
  await page.getByText('How is this calculated?').click();
  await expect(page.getByText('−$300.00')).toBeVisible();

  // Quick add an expense: 700 − 25.50 = 674.50
  await page.getByRole('button', { name: 'Add expense' }).first().click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Amount').fill('25.50');
  await dialog.getByLabel('What for?').fill('Coffee beans');
  await dialog.getByRole('button', { name: 'Add expense' }).click();
  await expect(dialog).toBeHidden();
  await expect(card.getByText('$674.50').first()).toBeVisible();
  await expect(page.getByText('Coffee beans', { exact: true })).toBeVisible();

  // Pay rent: the balance drops by 300 but it's no longer set aside, so available-to-spend is unchanged.
  await page.getByRole('button', { name: 'Mark Rent paid' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Record payment' }).click();
  await expect(page.getByRole('dialog')).toBeHidden();
  await expect(page.getByText(/Unpaid bills due through .* \(0\)/)).toBeVisible();
  await expect(card.getByText('$674.50').first()).toBeVisible();
  await expect(page.getByText('Across 1 account')).toBeVisible();

  // The payment appears in transactions and the bill shows as paid.
  await page.goto('/transactions');
  await expect(page.getByText('Rent', { exact: true })).toBeVisible();
  await expect(page.getByText('Bill payment')).toBeVisible();
  await page.goto('/bills');
  await expect(page.getByRole('heading', { name: 'Recently paid or skipped' })).toBeVisible();
});
