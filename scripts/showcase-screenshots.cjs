// Usage: node scripts/showcase-screenshots.cjs <file with test email and password on two lines> docs/showcase/screens
// Needs the local dev stack (web :3000). Use a throwaway local test user with sample data, never a real account.
// Captures real screenshots of the running app (local dev stack, sample data) for the showcase site.
const { createRequire } = require('module');
const req = createRequire(require('path').join(__dirname, '../apps/web/package.json'));
const { chromium } = req('@playwright/test');
const fs = require('fs');
const [email, password] = fs.readFileSync(process.argv[2], 'utf8').split('\n');
const out = process.argv[3];
const HIDE = 'nextjs-portal{display:none!important} p.truncate.text-xs.text-text-secondary{visibility:hidden}';

async function signIn(page) {
  await page.goto('http://localhost:3000/login');
  await page.getByLabel('Email').fill(email.trim());
  await page.getByLabel('Password').fill(password.trim());
  await page.getByRole('button', { name: 'Sign in' }).click();
  await page.waitForURL(/dashboard/);
}

async function shot(page, path, name, waitText, opts = {}) {
  await page.goto('http://localhost:3000' + path);
  await page.getByText(waitText).first().waitFor({ timeout: 20000 });
  await page.addStyleTag({ content: HIDE });
  await page.waitForTimeout(600);
  if (opts.before) await opts.before(page);
  await page.screenshot({ path: `${out}/${name}.png`, fullPage: !!opts.full });
  console.log('saved', name);
}

(async () => {
  const browser = await chromium.launch();
  const desk = await browser.newContext({ viewport: { width: 1280, height: 820 }, deviceScaleFactor: 1.5 });
  const p = await desk.newPage();
  await signIn(p);
  await shot(p, '/dashboard', 'dashboard', 'Available to spend');
  await shot(p, '/reports', 'reports', 'Income and spending by month', {
    before: async (pg) => { await pg.locator('svg[role=img] rect[tabindex]').nth(4).hover(); await pg.waitForTimeout(300); },
  });
  await shot(p, '/reports', 'reports-categories', 'How your biggest categories changed', {
    before: async (pg) => { await pg.getByText('Spending by category').first().scrollIntoViewIfNeeded(); await pg.mouse.wheel(0, 330); await pg.waitForTimeout(400); },
  });
  await shot(p, '/calendar', 'calendar', 'Calendar');
  await shot(p, '/bills', 'bills', 'Bills');
  await shot(p, '/budgets', 'budgets', 'Groceries');
  await shot(p, '/savings', 'savings', 'Emergency fund');
  await shot(p, '/notifications', 'notifications', 'Notifications');

  const phone = await browser.newContext({ viewport: { width: 390, height: 844 }, deviceScaleFactor: 2, isMobile: true, hasTouch: true });
  const m = await phone.newPage();
  await signIn(m);
  await shot(m, '/dashboard', 'phone-dashboard', 'Available to spend');
  await shot(m, '/dashboard', 'phone-quick-add', 'Available to spend', {
    before: async (pg) => { await pg.getByRole('button', { name: 'Add expense' }).first().click(); await pg.getByRole('dialog').waitFor(); await pg.getByRole('dialog').getByLabel('Amount').fill('6.75'); await pg.getByRole('dialog').getByLabel('What for?').fill('Coffee and a muffin'); await pg.waitForTimeout(300); },
  });
  await shot(m, '/reports', 'phone-reports', 'Income and spending by month');
  await browser.close();
})().catch((e) => { console.error(e.message); process.exit(1); });
