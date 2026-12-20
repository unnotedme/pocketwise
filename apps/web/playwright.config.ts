import { defineConfig, devices } from '@playwright/test';

/**
 * End-to-end tests run against a live stack: API on :8080 (with Postgres + Mailpit) and web on :3000.
 * Start them first (see README), then: pnpm --filter @pocketwise/web test:e2e
 */
export default defineConfig({
  testDir: './e2e',
  timeout: 30_000,
  retries: process.env.CI ? 1 : 0,
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:3000',
    trace: 'retain-on-failure',
  },
  projects: [
    { name: 'chromium', use: { ...devices['Desktop Chrome'] } },
    { name: 'mobile', use: { ...devices['Pixel 7'] } },
  ],
});
