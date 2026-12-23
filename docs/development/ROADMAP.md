# Roadmap

Each milestone ships with migrations, backend + frontend tests, passing CI, and updated docs.
A feature is not "done" while any part of it is a placeholder.

| Phase | Milestone | Contents | Status |
| --- | --- | --- | --- |
| 1 | Foundation | Monorepo, Docker Compose, PostgreSQL + Flyway, Spring Boot API, Next.js, Expo, shared packages, auth (register/login/refresh/logout/verify/reset/delete), profile & preferences, design system, onboarding steps 1–5, CI | **Complete** |
| 2 | Personal budgeting | Accounts (manual), categories, transactions + quick add, income sources + payday schedules, bills + recurrence + occurrences, dashboard (honest balances, available-to-spend), basic calendar, onboarding steps 6 (manual account), 7–8 | **Complete (see PROJECT_STATUS.md)** |
| 3 | Household & budgets | Households, invitations, roles, shared/private ownership enforcement, shared bills, combined dashboard, contribution calculator; **personal and household budgets, savings goals** (planned contributions then reduce available-to-spend) | **Complete (see PROJECT_STATUS.md)** |
| 4 | Bank connectivity | Provider port, mock adapter, Plaid sandbox, link/exchange, encrypted tokens, sync, dedup, pending→posted, webhooks, reconnect/revoke, optional "connect a bank" in onboarding step 6 | **Complete for development and sandbox (see PROJECT_STATUS.md); production needs a KMS cipher** |
| 5 | Automation | Notifications model, preferences, scheduler (timezone-aware, idempotent), email (Resend), FCM, Web Push, retries | **Complete** (FCM, Resend and real browser push not verified against the live services; iPhone push not built) |
| 6 | Mobile & reporting | Mobile feature parity, reports with accessible charts, a11y audit, performance, Playwright + Maestro E2E | **Complete with gaps** (mobile parity covers daily use, not setup; Maestro flows written but not run; manual a11y pass not done) |
| 7 | Beta | Production infra (IaC), security review, privacy review (PIPEDA), Google/Apple sign-in, docs, beta program | **Engineering complete with gaps**: Google/Apple sign-in on web only; Terraform not validated or applied; reviews are self-assessments (legal review and pen test still needed); beta not started |
| 8 | Money tools | Category rules, CSV/OFX/QFX statement import, repeating-charge (bill) suggestions, balance forecast and “Can I afford this?”, household settle-up | **Complete on API and web** (not in the mobile app yet) |

## Scope notes

- **Budgets and savings goals moved from phase 2 to phase 3** and shipped there, together with household budgets.
- **Transaction splits** (one expense split between members) were listed in the phase 3 schema but are deferred:
  sharing a whole transaction plus the contribution calculator covers the PRD's phase 3 needs. Revisit with reports.
- **Onboarding step 6** is "add an account manually" in phase 2; bank connection becomes an option there in phase 4.

## Phase 3 breakdown (as built)

1. Households, members, invitations (email), roles; ownership checks on every phase 2 resource.
2. Shared bills and transactions (`ownership`, `household_id`), private data never visible to others (tests per endpoint).
3. Budgets (personal + household) with category limits and judgment-free progress.
4. Savings goals with planned monthly contributions, wired into available-to-spend.
5. Combined household dashboard and contribution calculator.
