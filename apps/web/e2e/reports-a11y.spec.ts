import AxeBuilder from '@axe-core/playwright';
import { expect, test } from '@playwright/test';
import { registerAndOnboard } from './helpers';

/**
 * Phase 6: reports against the live stack, and an automated WCAG 2.2 A/AA scan of the main screens.
 * Automated scans catch only part of WCAG; the manual checklist is in docs/development/ACCESSIBILITY.md.
 */
const PAGES = ['/dashboard', '/transactions', '/transactions/import', '/transactions/rules', '/forecast', '/income', '/bills', '/calendar', '/accounts', '/household', '/budgets', '/reports', '/savings', '/notifications', '/settings'];

test('an expense shows up in reports, chart and table alike', async ({ page, isMobile }) => {
  test.skip(isMobile, 'Runs once, on desktop.');
  test.setTimeout(90_000);
  await registerAndOnboard(page, 'reports');
  await page.goto('/reports');
  await expect(page.getByText('Nothing to report yet')).toBeVisible();

  await page.getByRole('button', { name: 'Add expense' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Amount').fill('42.50');
  await dialog.getByLabel('What for?').fill('Farmers market');
  await dialog.getByLabel('Category (optional)').selectOption({ label: 'Groceries' });
  await dialog.getByRole('button', { name: 'Add expense' }).click();
  await expect(dialog).toBeHidden();

  await page.reload();
  await expect(page.getByText('Groceries was the largest at $42.50 (100%).')).toBeVisible();
  await page.getByRole('button', { name: 'Show as table' }).first().click();
  await expect(page.getByRole('table', { name: 'Income and spending by month' })).toContainText('$42.50');
});

test('main screens have no automatically detectable WCAG 2.2 A/AA violations', async ({ page }) => {
  test.setTimeout(150_000);
  await registerAndOnboard(page, 'axe');
  for (const path of PAGES) {
    await page.goto(path);
    await expect(page.locator('main h1').first()).toBeVisible();
    await page.waitForLoadState('networkidle');
    const results = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa']).analyze();
    const summary = results.violations.map((v) => `${path}: ${v.id} (${v.impact}) ${v.nodes.map((n) => n.target.join(' ')).slice(0, 3).join(', ')}`);
    expect(summary, summary.join('\n')).toEqual([]);
  }
});
