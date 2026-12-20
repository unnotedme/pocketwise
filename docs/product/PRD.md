# Pocketwise — Product Requirements Document

> **Your money. Your household. Your plans.**

Status: Draft v0.1 (Milestone 1 — Foundation) · Owner: Product · Last updated: 2026-12-20

## 1. Vision

Pocketwise helps individuals and couples understand their finances, track spending,
manage income, organize bills, plan budgets and coordinate shared household expenses —
without the coldness of traditional banking software.

Every screen should help the user answer one of three questions:

1. **How much money do I have?**
2. **What needs to be paid next?**
3. **How much can I safely spend?**

## 2. Target users

| Persona | Need | Key features |
| --- | --- | --- |
| Solo young professional | Know what's left after rent and bills until next payday | Income schedules, bills, available-to-spend |
| Couple sharing a home | Split shared costs fairly while keeping some spending private | Households, shared/private ownership, contribution calculator |
| Family | Coordinate recurring household bills and reminders | Household bills, responsible member, reminders |
| Privacy-conscious user | Budget without connecting a bank | Fully functional manual entry |

Initial market: **Canada**. Default currency **CAD**, default timezone **America/Halifax**
(both user-configurable). The data model supports multiple currencies from day one.

## 3. Principles

- **Calm, not judgmental.** Never shame overspending. Use "You've used 92% of this budget",
  not "You blew your budget".
- **Honest numbers.** Clearly separate *bank balance*, *budget remaining*, *confirmed income*,
  *expected income* and *available-to-spend estimate*. Expected salary is never shown as
  money already received.
- **Explain calculations.** Every derived number (available-to-spend, contributions) has a
  "How is this calculated?" explanation.
- **Fast capture.** Adding an expense takes a few seconds: amount + description are enough;
  everything else has smart defaults.
- **Bank-optional.** Bank connectivity is never required, at onboarding or later.
- **Private by default.** Joining a household never exposes private transactions.
- **Accessible.** WCAG 2.2 AA target, keyboard and screen reader support, reduced motion.

## 4. Scope by module

### 4.1 Accounts & authentication (Milestone 1)
Registration, login, logout, email verification, password recovery, secure sessions,
profile, preferences (currency, timezone, locale), account deletion. Optional Google and
Apple sign-in are planned for a later milestone (see ROADMAP).

### 4.2 Onboarding
1. Welcome · 2. Profile · 3. Currency · 4. Timezone · 5. Mode (personal / personal + household)
· 6. Connect bank (optional) · 7. Income sources · 8. Recurring bills · 9. Initial dashboard.
Optional steps are skippable. Steps 6–8 are delivered with their modules; until then the
onboarding flow ends after step 5 and links to the dashboard.

### 4.3 Dashboard
Bank balance, available-to-spend estimate, monthly income received vs. expected, monthly
expenses, budget progress, upcoming bills, next payday, recent transactions, savings goals,
personal and household summaries. Keep it uncluttered: at most one chart above the fold.

**Available-to-spend (v1 definition):**
`confirmed balance of included accounts − unpaid bills due before next payday − planned
savings contributions before next payday`. Expected income is *not* added until confirmed.
Shown as an estimate with an explanation drawer.

### 4.4 Income
Multiple sources (salary, freelance, side business, benefits, other); gross/net flag;
frequencies weekly, biweekly, twice-monthly, monthly, quarterly, annually, irregular;
generated payday occurrences; manual or bank-matched confirmation; payment history.

### 4.5 Expenses / transactions
Description, amount, currency, category, date, account, payment method, notes, ownership
(`PRIVATE`/`SHARED`), source (`MANUAL`/`BANK_IMPORT`/`RECURRING`/`ADJUSTMENT`), status.
15 default categories plus custom categories. Quick-add with minimal fields.

### 4.6 Bills
Recurring bills with schedules (weekly, biweekly, monthly, quarterly, annual), end-of-month
handling, statuses (`UPCOMING`, `DUE`, `PAID`, `OVERDUE`, `SKIPPED`, `CANCELLED`), occurrence
history, payment records, and matching against imported bank transactions to avoid duplicates.

### 4.7 Households
Create, invite by email, accept/decline, leave, remove (role-based: `OWNER`, `MEMBER`),
shared budgets and bills, explicitly shared income, private data isolation.

### 4.8 Contribution calculator
50/50, income-proportional (explicit basis, default net), custom percentages, custom fixed
amounts — showing each member's suggested contribution and the arithmetic.

### 4.9 Bank connectivity
Provider abstraction (Plaid candidate), server-side token exchange, encrypted access tokens,
transaction import/dedup, pending→posted handling, balances, webhooks (verified, idempotent),
reconnect, revoke, last-sync display. A clearly labelled mock provider for development.

### 4.10 Budgets, calendar, notifications, reports
Monthly/category/personal/household budgets with configurable warnings; financial calendar;
in-app/email/push/web-push reminders with preferences, retries and idempotency; reports
(income vs. expenses, category breakdown, trends, personal vs. shared) with accessible charts.

## 5. Non-functional requirements

- Money stored as `NUMERIC(19,2)` and computed with `BigDecimal` / integer-safe utilities.
- All timestamps stored in UTC; user-facing dates computed in the user's timezone.
- Server-side authorization on every request; household access checked per operation.
- No bank credentials stored; provider tokens encrypted, never sent to clients.
- No passwords, tokens, account numbers or sensitive PII in logs.
- p95 API latency < 300 ms for dashboard reads at beta scale.

## 6. Out of scope (initial release)

Investment tracking, tax filing, credit score, bill payment execution, multi-household
membership per user (one household per user in v1; model allows more later).

## 7. Assumptions (documented decisions)

| # | Assumption |
| --- | --- |
| A1 | A user belongs to at most one household in v1. |
| A2 | Amounts are stored with 2 decimal places; zero-decimal / 3-decimal currencies are a later concern. |
| A3 | No currency conversion in v1: totals are grouped per currency; dashboard uses the user's default currency. |
| A4 | Email is the account identifier; verification required before joining a household or connecting a bank, but not before basic use. |
| A5 | Weeks start on Sunday for display (Canadian convention), configurable later. |
| A6 | "Twice monthly" defaults to the 15th and last day of month, configurable per source. |

## 8. Success metrics (beta)

- Time to first expense < 60 s from sign-up.
- ≥ 60% of week-1 users add a bill or income source.
- Zero private-data leakage incidents across households (verified by automated tests).
