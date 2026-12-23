import { expect, test, type Page } from '@playwright/test';

/**
 * Phase 8 money tools against the live stack: a statement import with a category rule, the re-import guard,
 * undo, and the "Can I afford this?" check on Plan ahead.
 */
function halifaxDate(days: number): string {
  const today = new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Halifax' }).format(new Date());
  const d = new Date(`${today}T12:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

async function registerWithAccount(page: Page) {
  const email = `e2e-m-${Date.now()}-${Math.random().toString(36).slice(2, 8)}@example.com`;
  await page.goto('/register');
  await page.getByLabel('What should we call you?').fill('Riley');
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
  await page.getByLabel('Account name').fill('Everyday chequing');
  await page.getByLabel('Current balance').fill('1000');
  await page.getByRole('button', { name: 'Add account' }).click();
  await page.getByRole('button', { name: 'Skip for now' }).click(); // income
  await page.getByRole('button', { name: 'Skip and go to my dashboard' }).click(); // bills
  await expect(page).toHaveURL(/\/dashboard$/);
}

test('import a bank CSV, skip it the second time, undo it, and check a purchase', async ({ page, isMobile }) => {
  test.skip(isMobile, 'Runs once, on desktop.');
  test.setTimeout(90_000);
  await registerWithAccount(page);

  await page.goto('/transactions/rules');
  await page.getByLabel('When the description contains').fill('sobeys');
  await page.getByLabel('Use the category').selectOption({ label: 'Groceries' });
  await page.getByRole('button', { name: 'Add rule' }).click();
  await expect(page.getByText(/Added “sobeys” → Groceries/)).toBeVisible();

  const csv = ['Date,Description,Amount', `${halifaxDate(-5)},SOBEYS #432,-82.10`, `${halifaxDate(-3)},PAYROLL ACME,1500.00`, `${halifaxDate(-1)},Bad line,oops`].join('\n');
  const file = { name: 'statement.csv', mimeType: 'text/csv', buffer: Buffer.from(csv) };

  await page.goto('/transactions/import');
  await page.getByLabel('Statement file').setInputFiles(file);
  await page.getByRole('button', { name: 'Preview' }).click();
  await expect(page.getByText(/3 lines read: 2 new, 1 we couldn’t read/)).toBeVisible();
  await expect(page.getByLabel('Category for line 2')).toHaveValue(/.+/); // suggested by the rule
  await page.getByRole('button', { name: 'Import 2 transactions' }).click();
  await expect(page.getByText(/Imported 2 transactions into Everyday chequing/)).toBeVisible();

  await page.getByLabel('Statement file').setInputFiles(file);
  await page.getByRole('button', { name: 'Preview' }).click();
  await expect(page.getByText(/2 imported before/)).toBeVisible();
  await expect(page.getByRole('button', { name: 'Import 0 transactions' })).toBeDisabled();

  await page.getByRole('button', { name: 'Undo the import of statement.csv' }).click();
  await expect(page.getByText('· undone')).toBeVisible();

  await page.goto('/forecast');
  await expect(page.getByRole('heading', { name: 'Plan ahead', level: 1 })).toBeVisible();
  await page.getByLabel('Amount').fill('300');
  await page.getByLabel('Count my usual everyday spending').uncheck();
  await page.getByRole('button', { name: 'Check' }).click();
  await expect(page.getByText('Looks comfortable')).toBeVisible();
});
