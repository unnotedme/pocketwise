import { expect, test } from '@playwright/test';

/**
 * Plaid Link itself can't run here (it needs Plaid credentials), so a stand-in window takes its place, added to the
 * page the way the real one is. This checks our side: the window can be clicked, and the result reaches the API.
 */
const PLAID_STAND_IN = `
window.Plaid = { create: (c) => {
  const el = document.createElement('div');
  el.style.cssText = 'position:fixed;inset:0;z-index:9999;background:#fff';
  el.innerHTML = '<label>Bank username <input id="plaid-user"></label><button id="plaid-ok">Finish at bank</button><button id="plaid-x">Leave bank window</button>';
  return {
    open: () => {
      document.body.appendChild(el);
      el.querySelector('#plaid-ok').onclick = () => c.onSuccess('public-stand-in');
      el.querySelector('#plaid-x').onclick = () => c.onExit(null);
    },
    destroy: () => el.remove(),
  };
} };`;

test('the bank sign-in window is usable and its result reaches Pocketwise', async ({ page }) => {
  const email = `e2e-plaid-${Date.now()}-${Math.random().toString(36).slice(2, 8)}@example.com`;
  await page.route('https://cdn.plaid.com/**', (r) => r.fulfill({ contentType: 'text/javascript', body: PLAID_STAND_IN }));
  await page.route('**/api/v1/bank/status', (r) =>
    r.fulfill({ json: { available: true, provider: 'PLAID', providerLabel: 'Plaid', mock: false, emailVerified: true, connectionCount: 0, maxConnections: 10 } }),
  );
  await page.route('**/api/v1/bank/link-token', (r) =>
    r.fulfill({ json: { linkToken: 'link-stand-in', expiresAt: '2099-01-01T00:00:00Z', provider: 'PLAID', mock: false } }),
  );
  let sent: unknown;
  await page.route('**/api/v1/bank/connections', (r) => {
    if (r.request().method() !== 'POST') return r.fulfill({ json: [] });
    sent = r.request().postDataJSON();
    return r.fulfill({
      json: { id: 'c1', institutionName: 'Test Bank', provider: 'PLAID', mock: false, status: 'ACTIVE', lastSyncedAt: null, connectedAt: new Date().toISOString(), message: null, accounts: [] },
    });
  });

  await page.goto('/register');
  await page.getByLabel('What should we call you?').fill('Sam');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill('e2e-long-passphrase');
  await page.getByRole('checkbox').check();
  await page.getByRole('button', { name: 'Create account' }).click();
  await page.getByRole('button', { name: "Let's go" }).click();
  for (let i = 0; i < 4; i++) await page.getByRole('button', { name: 'Continue' }).click(); // name to budgeting style

  await page.getByRole('button', { name: 'Connect a bank' }).click();
  await page.getByRole('checkbox', { name: /I agree to share read-only data/ }).check();
  await page.getByRole('button', { name: 'Continue to your bank' }).click();

  // Leaving the bank's window comes back to our dialog, with the consent still ticked.
  await page.getByRole('button', { name: 'Leave bank window' }).click({ timeout: 5_000 });
  await expect(page.getByRole('checkbox', { name: /I agree to share read-only data/ })).toBeChecked();

  await page.getByRole('button', { name: 'Continue to your bank' }).click();
  await page.getByLabel('Bank username').click({ timeout: 5_000 });
  await page.keyboard.type('someone');
  await expect(page.getByLabel('Bank username')).toHaveValue('someone');
  await page.getByRole('button', { name: 'Finish at bank' }).click();
  await expect(page.getByRole('dialog')).toHaveCount(0);
  expect(sent).toEqual({ publicToken: 'public-stand-in', consent: true });
});
