# Roadmap

Each milestone ships with migrations, backend + frontend tests, passing CI, and updated docs.
A feature is not "done" while any part of it is a placeholder.

| Phase | Milestone | Contents | Status |
| --- | --- | --- | --- |
| 1 | Foundation | Monorepo, Docker Compose, PostgreSQL + Flyway, Spring Boot API, Next.js, Expo, shared packages, auth (register/login/refresh/logout/verify/reset/delete), profile & preferences, design system, onboarding steps 1–5, CI | **Complete (see PROJECT_STATUS.md)** |
| 2 | Personal budgeting | Accounts (manual), categories, transactions + quick add, income sources + payday schedules, bills + recurrence + occurrences, dashboard (honest balances, available-to-spend), basic calendar, onboarding steps 7–8 | Next |
| 3 | Household | Households, invitations, roles, shared/private ownership enforcement, shared budgets/bills, combined dashboard, contribution calculator | |
| 4 | Bank connectivity | Provider port, mock adapter, Plaid sandbox, link/exchange, encrypted tokens, sync, dedup, pending→posted, webhooks, reconnect/revoke, onboarding step 6 | |
| 5 | Automation | Notifications model, preferences, scheduler (timezone-aware, idempotent), email (Resend), FCM, Web Push, retries | |
| 6 | Mobile & reporting | Mobile feature parity, reports with accessible charts, a11y audit, performance, Playwright + Maestro E2E | |
| 7 | Beta | Production infra (IaC), security review, privacy review (PIPEDA), Google/Apple sign-in, docs, beta program | |

## Phase 2 breakdown (proposed order)

1. `recurrence` engine (pure, heavily unit-tested: month-end clamping, leap years, twice-monthly, DST-free date math).
2. Categories (system defaults seeded via migration) + manual accounts.
3. Transactions CRUD, filtering, pagination; quick-add UI (web + mobile).
4. Income sources + occurrence generation + confirmation.
5. Bills + occurrences + status transitions + payments.
6. Dashboard aggregation endpoint + UI; calendar endpoint + month view.
