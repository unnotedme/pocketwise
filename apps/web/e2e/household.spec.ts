import { expect, test, type Browser, type Page } from '@playwright/test';

/**
 * Phase 3 against the live stack: two people form a household; shared items are visible and
 * read-only to the other member, private ones never are; the calculator splits shared bills.
 * Email confirmation goes through Mailpit's API (local dev mail catcher on :8025).
 */
const MAILPIT = process.env.E2E_MAILPIT_URL ?? 'http://localhost:8025';

async function confirmLink(email: string): Promise<string> {
  for (let i = 0; i < 30; i++) {
    const res = await fetch(`${MAILPIT}/api/v1/search?query=${encodeURIComponent(`to:"${email}" subject:"Confirm"`)}`);
    const { messages } = (await res.json()) as { messages: { ID: string }[] };
    if (messages.length > 0) {
      const msg = (await (await fetch(`${MAILPIT}/api/v1/message/${messages[0]!.ID}`)).json()) as { Text: string };
      const link = msg.Text.match(/https?:\/\/\S+verify-email\?token=\S+/)?.[0];
      if (link) return link;
    }
    await new Promise((r) => setTimeout(r, 300));
  }
  throw new Error(`No confirmation email for ${email}`);
}

async function person(browser: Browser, name: string): Promise<{ page: Page; email: string }> {
  const page = await (await browser.newContext()).newPage();
  const email = `e2e-h-${name.toLowerCase()}-${Date.now()}-${Math.random().toString(36).slice(2, 8)}@example.com`;
  await page.goto('/register');
  await page.getByLabel('What should we call you?').fill(name);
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
  await page.getByRole('button', { name: 'Skip and go to my dashboard' }).click();
  await expect(page).toHaveURL(/\/dashboard$/);
  await page.goto(await confirmLink(email));
  await expect(page.getByText('Email confirmed')).toBeVisible();
  return { page, email };
}

test('share with a household without exposing private spending', async ({ browser, isMobile }) => {
  test.skip(isMobile, 'Two-person flow runs once, on desktop.');
  test.setTimeout(90_000);
  const alex = await person(browser, 'Alex');
  const blair = await person(browser, 'Blair');

  // Alex starts a household and invites Blair.
  await alex.page.goto('/household');
  await alex.page.getByLabel('Household name').fill('Maple Street');
  await alex.page.getByRole('button', { name: 'Create household' }).click();
  await expect(alex.page.getByRole('heading', { name: 'Maple Street', level: 1 })).toBeVisible();
  await alex.page.getByLabel('Invite by email').fill(blair.email);
  await alex.page.getByRole('button', { name: 'Send invite' }).click();
  await expect(alex.page.getByText(`Invitation sent to ${blair.email}.`)).toBeVisible();

  // Blair accepts.
  await blair.page.goto('/household');
  await blair.page.getByRole('button', { name: 'Join Maple Street' }).click();
  await expect(blair.page.getByRole('heading', { name: 'Maple Street', level: 1 })).toBeVisible();

  // Alex records one private and one shared expense, and a shared bill.
  const addTransaction = async (description: string, amount: string, share: boolean) => {
    await alex.page.goto('/transactions');
    await alex.page.getByRole('button', { name: 'Add transaction' }).first().click();
    const dialog = alex.page.getByRole('dialog');
    await dialog.getByLabel('Amount').fill(amount);
    await dialog.getByLabel('Description').fill(description);
    if (share) await dialog.getByLabel('Share this transaction with Maple Street').check();
    await dialog.getByRole('button', { name: 'Add transaction' }).click();
    await expect(dialog).toBeHidden();
  };
  await addTransaction('Birthday present', '40', false);
  await addTransaction('Groceries for both', '120', true);

  await alex.page.goto('/bills');
  await alex.page.getByRole('button', { name: 'Add bill' }).first().click();
  const billDialog = alex.page.getByRole('dialog');
  await billDialog.getByLabel('Bill name').fill('Internet');
  await billDialog.getByLabel('Amount').fill('90');
  await billDialog.getByLabel('Share this bill with Maple Street').check();
  await billDialog.getByRole('button', { name: 'Add bill' }).click();
  await expect(billDialog).toBeHidden();

  // Blair sees only the shared expense, read-only.
  await blair.page.goto('/transactions');
  await blair.page.getByText('Shared in Maple Street').click();
  await expect(blair.page.getByText('Groceries for both')).toBeVisible();
  await expect(blair.page.getByText('Shared by Alex')).toBeVisible();
  await expect(blair.page.getByText('Birthday present')).toHaveCount(0);
  await blair.page.getByText('Groceries for both').click();
  await expect(blair.page.getByRole('dialog').getByText('Only Alex can change this.')).toBeVisible();
  await blair.page.keyboard.press('Escape');

  // Blair can see the shared bill but not edit it; Alex pays it by default.
  await blair.page.goto('/bills');
  await blair.page.getByText('All shared in Maple Street').click();
  await expect(blair.page.getByRole('heading', { name: 'Internet' })).toBeVisible();
  await expect(blair.page.getByText('Added by Alex · paid by Alex')).toBeVisible();
  await expect(blair.page.getByRole('button', { name: 'Delete Internet' })).toHaveCount(0);

  // The household summary counts only shared spending, and the calculator splits the bill.
  await blair.page.goto('/household');
  await expect(blair.page.getByText('$120.00').first()).toBeVisible();
  await blair.page.getByRole('button', { name: 'Calculate' }).click();
  await expect(blair.page.getByText('$45.00', { exact: true })).toHaveCount(2);
});
