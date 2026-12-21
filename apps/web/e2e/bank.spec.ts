import { expect, test } from '@playwright/test';

/**
 * Phase 4 against the live stack with the development mock bank (POCKETWISE_BANK_PROVIDER=mock, the dev
 * profile default). Connects with consent, sees imported accounts and transactions, posts pending
 * activity, recovers from a "sign in again", and disconnects keeping the data.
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

test('connect the development mock bank, sync, repair and disconnect', async ({ page, isMobile }) => {
  test.skip(isMobile, 'Runs once, on desktop.');
  test.setTimeout(90_000);
  const email = `e2e-bank-${Date.now()}-${Math.random().toString(36).slice(2, 8)}@example.com`;
  await page.goto('/register');
  await page.getByLabel('What should we call you?').fill('Robin');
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

  // Step 6: connecting needs a confirmed email, so it's offered but not available yet.
  await expect(page.getByRole('button', { name: 'Connect a bank' })).toBeDisabled();
  await page.getByRole('button', { name: 'Skip for now' }).click(); // account
  await page.getByRole('button', { name: 'Skip for now' }).click(); // income
  await page.getByRole('button', { name: 'Skip and go to my dashboard' }).click();
  await page.goto(await confirmLink(email));
  await expect(page.getByText('Email confirmed')).toBeVisible();

  // Consent, then the clearly labelled mock bank.
  await page.goto('/accounts');
  await page.getByRole('button', { name: 'Connect a bank' }).click();
  await expect(page.getByText('We never see your bank password.')).toBeVisible();
  await page.getByRole('checkbox', { name: /I agree to share read-only data/ }).check();
  await page.getByRole('button', { name: 'Continue to your bank' }).click();
  await expect(page.getByText('Development mock bank: test data only')).toBeVisible();
  await page.getByRole('button', { name: 'Sign in to the mock bank' }).click();

  const connections = page.getByRole('region', { name: 'Bank connections' });
  await expect(page.getByRole('heading', { name: 'Development Mock Bank', level: 3 })).toBeVisible();
  await expect(page.getByText('Test data', { exact: true })).toBeVisible();
  await expect(page.getByText('Connected', { exact: true })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Mock Chequing' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Mock Visa' })).toBeVisible();
  await expect(page.getByText('Linked to bank').first()).toBeVisible();

  // Imported transactions are marked, and the pending one says so.
  await page.goto('/transactions');
  await expect(page.getByText('Gas Station 24')).toBeVisible();
  await expect(page.getByText('Pending', { exact: true }).first()).toBeVisible();
  await expect(page.getByText('From bank', { exact: true }).first()).toBeVisible();

  // Bank fields are locked in the form.
  await page.getByText('Gas Station 24').click();
  await expect(page.getByText(/Pending at your bank/)).toBeVisible();
  await expect(page.getByLabel('Amount')).toBeDisabled();
  await page.keyboard.press('Escape');

  // New activity posts the pending items.
  await page.goto('/accounts');
  await page.getByText('Development tools (mock bank only)').click();
  await page.getByRole('button', { name: 'Simulate new activity' }).click();
  await expect(page.getByText(/Up to date: 2 new, 2 updated/)).toBeVisible();

  // The bank asks for a sign-in; reconnecting repairs it.
  await page.getByRole('button', { name: 'Simulate “sign in again”' }).click();
  await expect(page.getByText('Needs you to sign in', { exact: true })).toBeVisible();
  await expect(page.getByText(/needs you to sign in again/)).toBeVisible();
  await page.getByRole('button', { name: 'Reconnect' }).click();
  await page.getByRole('button', { name: 'Sign in to the mock bank again' }).click();
  await expect(page.getByText('Connected', { exact: true })).toBeVisible();

  // Disconnect, keeping what was imported.
  await page.getByRole('button', { name: 'Disconnect' }).click();
  await expect(page.getByRole('radio', { name: /Keep it/ })).toBeChecked();
  await page.getByRole('dialog').getByRole('button', { name: 'Disconnect' }).click();
  await expect(connections.getByRole('heading', { name: 'Development Mock Bank' })).toBeHidden();
  await expect(page.getByRole('heading', { name: 'Mock Chequing' })).toBeVisible();
  await expect(page.getByText('Linked to bank')).toHaveCount(0);
});
