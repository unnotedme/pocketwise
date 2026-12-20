# Project Status

_Last updated: 2026-12-20_

## Current stage
**Phase 2: Personal budgeting.** Complete on branch `feature/phase-2-personal-budgeting`; see "Verification (Phase 2)".
Phase 1 (Foundation) is complete. Next up: **Phase 3: Household & budgets** (budgets and savings goals moved here, see ROADMAP).

## Phase 2: Personal budgeting (completed features)

### API
- Flyway `V2__personal_budgeting`: categories (20 seeded system defaults), financial_accounts, transactions,
  income_sources, income_occurrences, bills, bill_occurrences, bill_payments.
- **Recurrence engine** (pure Java): once, weekly, biweekly, twice-monthly, monthly, quarterly, annually, irregular;
  intervals; month-end clamping (31 → last day, leap years); end dates; capped at 1000 dates; 2000–2100 anchors.
- **Categories:** system and custom, archive and restore; type rules (debits need expense categories; credits may be refunds).
- **Manual accounts:** computed, signed balances (liabilities negative); "restate balance as of now"; last-4 mask only.
- **Transactions:** CRUD (soft delete), transfers between accounts, filters (date range, account, category, type,
  text search, uncategorized), pagination ≤ 100.
- **Income:** sources with schedules; lazily generated, idempotent paydays; receive (records a credit), mark missed, undo.
- **Bills:** schedules, stop/resume, per-occurrence amount, partial payments, skip/unskip, undo payment; DUE/OVERDUE
  derived in the user's timezone. Paying records a linked expense; deleting that transaction undoes the payment.
- **Dashboard:** balances, available-to-spend with every term exposed, month totals, spending by category, upcoming
  bills and income, recent transactions. **Calendar:** bills, paydays and daily totals for a range.
- **Account deletion** now hard-deletes all of the user's financial data in the same transaction.
- `/actuator/health` no longer depends on the mail server (mail health indicator disabled).

### Web
- Pages: Dashboard (real data, "How is this calculated?", setup checklist, mark bills paid / income received),
  Accounts, Transactions (month navigation, search, filters, pagination, add/edit/delete), Income, Bills,
  Calendar (Sunday-first month grid with an accessible day list), Settings → Categories.
- Global **Add expense** quick-add (sidebar and mobile header).
- Onboarding steps 6–8: add an account, income and bills (each skippable); preferences now saved before those steps.
- Nav: Accounts added; Budgets & Savings marked "Soon" (phase 3).
- Language follows the brand rules: spending is never shown in red, and overdue bills are labelled "Past due".

### Mobile
- Home: available-to-spend with an expandable explanation, balances, next payday, month totals and what's coming up.
- Activity: paginated transaction list. Add: quick-add expense with category chips.
- Calendar: 30-day agenda of bills and paydays with **Mark paid** / **Received** (native confirm dialog).

### Shared packages
- `types`: all budgeting wire types, label maps, date helpers (`todayIn`, `monthGrid`, `relativeDay`, `describeSchedule`, …).
- `validation`: amount parsing (strips `$`, spaces, commas), schedule, transaction, quick-add, account, category, income,
  bill and payment schemas.
- `api-client`: categories, accounts, transactions, income, bills, dashboard and calendar namespaces.

## Verification (Phase 2, run on 2026-12-20)
| Check | Result |
| --- | --- |
| API `./mvnw test` (JUnit 5 + Testcontainers PostgreSQL) | **99 passed**, 0 failed (54 phase 1 + 24 recurrence + 21 budgeting integration) |
| `packages/*` Vitest | **68 passed** (tokens 25, validation 24, types 11, api-client 8) |
| Web Vitest + RTL | **16 passed** (6 new: money display, available-to-spend explanation, quick-add) |
| Web `eslint`, `tsc --noEmit`, `next build` | Clean / succeeded (21 routes) |
| Mobile jest-expo + RNTL | **7 passed** (2 new: quick-add) |
| Mobile `tsc`, `expo lint`, `expo export --platform ios` | Clean / bundle succeeded |
| Playwright E2E against the live stack (Docker Postgres, API, Next dev), desktop Chromium + Pixel 7 | **4/4 passed**: auth flow, plus a new budgeting flow (onboarding with account/income/bill → $700 available → quick add → $674.50 → pay rent → bill no longer set aside, balance reduced) |
| Visual check (screenshots of onboarding, dashboard, calendar, mobile-web dashboard) | Reviewed; arithmetic verified by hand |

Bugs found and fixed during that verification: a bill payment recorded without an account (so the balance didn't move)
now defaults to the everyday account; form selects lost their default while categories/accounts were loading; a
reactive form reset could wipe text being typed.

## Running the iOS app locally
1. `docker compose up -d postgres mailpit`, then the API: `PORT=8088 ./mvnw spring-boot:run` (in `apps/api`).
2. `apps/mobile/.env.local` (git-ignored): `EXPO_PUBLIC_API_URL=http://localhost:8088`.
3. `python3 scripts/seed-dev-data.py` creates a demo user with sample data (local APIs only).
4. `pnpm --filter @pocketwise/mobile ios` (or `npx expo prebuild -p ios`, then open
   `apps/mobile/ios/Pocketwise.xcworkspace` in Xcode and press Run while `npx expo start` is running).
   Needs Xcode selected (`sudo xcode-select -s /Applications/Xcode.app/Contents/Developer`) and CocoaPods.

## Phase 2 known gaps / limitations
- **Mobile parity:** mobile can't yet create or edit accounts, income sources or bills, edit or delete transactions,
  pay a different amount or date, or manage categories. These are web-only for now (planned for phase 6).
- Mobile now builds with Xcode 26.3 and runs in the iOS Simulator (checked on an iPhone 17 Pro against the local API with
  demo data; Home numbers verified by hand). Still not run on a physical device, and there are no Maestro flows yet.
- **Local patch:** `patches/expo-modules-jsi@58.0.24.patch` works around a Swift 6.2 (Xcode 26.3) data-race error in
  Expo's `expo-modules-jsi`. macOS 15 can't run Xcode 26.4+, which compiles the unpatched code. Drop the patch when
  upgrading Xcode or Expo.
- No currency conversion: accounts and transactions in non-default currencies are excluded from dashboard totals (flagged in the UI).
- The `Idempotency-Key` header is not enforced yet (schedule generation is idempotent by DB constraint).
- Reminder days are stored on bills, but no reminders are sent until phase 5.
- No charts library yet: the spending breakdown is an accessible bar list (Recharts arrives with phase 6 reports).
- Soft-deleted transactions and bills of active users are kept indefinitely; a purge policy is still to be decided.
- The dev machine was low on disk during this phase (Docker ran out of space once and had to be restarted; ~7.7 GB free).

## Phase 1: Foundation

## Completed features

### Platform
- pnpm monorepo (`apps/api`, `apps/web`, `apps/mobile`, `packages/*`), strict TypeScript everywhere.
- Docker Compose: PostgreSQL 17 (host port 5433) and Mailpit; `full` profile adds API and web containers.
- Dockerfiles for API (multi-stage, non-root, JRE 21) and web (Next.js standalone, non-root).
- GitHub Actions CI: API `mvn verify` (with Testcontainers), TS lint/typecheck/test, web build, iOS bundle, Playwright E2E.

### API (Spring Boot 4.2)
- Flyway `V1`: `users`, `refresh_tokens`, `user_tokens`, `user_consents`, `audit_logs`.
- Authentication: register, login, refresh (rotating with reuse detection), logout, email verification,
  resend verification, forgot/reset password. HS256 access tokens (15 min) and opaque refresh tokens (30 days, hashed).
- Web sessions use an HttpOnly, SameSite=Lax, path-scoped cookie plus a CSRF header check. Mobile gets the refresh token in the body (stored in the keychain).
- Users: profile and preferences (currency, IANA timezone, locale, budgeting mode), onboarding completion,
  change password (revokes other sessions), account deletion (PII anonymized, sessions revoked), consent history.
- Security: BCrypt via a delegating encoder, timing-equalized login, per-IP auth throttling, per-email lockout,
  account-enumeration-safe forgot password, RFC 9457 problem responses, security headers, audit log with salted IP hashes.
- Email port with an SMTP adapter (Mailpit in dev). Tokens are never logged.
- Common: `MoneyMath` (BigDecimal, HALF_EVEN, exact even split), `TimeZones`, `Currencies`.
- OpenAPI/Swagger UI (disabled in `prod`).

### Shared packages
- `@pocketwise/design-tokens`: colours, spacing, radii, type and motion; Tailwind v4 `@theme` CSS; tests for sync and WCAG contrast.
- `@pocketwise/types`: API DTO types, plus money helpers that use integer cents (bigint).
- `@pocketwise/validation`: Zod schemas shared by web and mobile.
- `@pocketwise/api-client`: typed client with single-flight token refresh, web/mobile token stores, and `ApiError`.

### Web (Next.js 16)
- Landing page; register, login, forgot/reset password and verify-email pages; 5-step onboarding (welcome, profile, currency, timezone, mode).
- App shell: sidebar with all 9 sections, a mobile menu, user block and sign out.
- Dashboard: greeting in the user's timezone, email-verification banner, and an honest empty state (no sample numbers).
- Settings: profile and preferences, change password, delete account (password plus typed confirmation).
- Component library: Button, Input, Select, Label, Field (a11y wiring), Card, Alert, Dialog, Badge, EmptyState, Spinner, Logo, PageHeader.
- Accessibility: skip link, visible focus, reduced-motion support, labelled controls, live regions, 44px touch targets.

### Mobile (Expo SDK 58)
- Expo Router with auth, onboarding and tabs groups. Bottom tabs: Home, Activity, Add, Calendar, Household.
- Login, register and forgot password; single-screen onboarding; profile/settings screen (preferences, sign out).
- Refresh token in `expo-secure-store`; theme generated from the shared tokens.

## Verification (Phase 1, run on 2026-12-20)
| Check | Result |
| --- | --- |
| API `./mvnw test` (JUnit 5 + Testcontainers PostgreSQL) | **54 passed**, 0 failed |
| `packages/*` Vitest | **56 passed** (tokens 25, validation 19, api-client 7, types 5) |
| Web Vitest + RTL | **10 passed** |
| Web `eslint`, `tsc --noEmit`, `next build` | Clean / succeeded |
| Mobile jest-expo + RNTL | **5 passed** |
| Mobile `tsc`, `expo lint`, `expo export --platform ios` | Clean / bundle succeeded |
| Playwright E2E (register → onboarding → dashboard → reload → sign out → sign in), desktop + Pixel 7 × 5 repeats | **10/10 passed** against the live stack |
| API boot against Docker Postgres (Flyway V1 applied), emails delivered to Mailpit | Confirmed |
| `docker compose --profile full build` (API + web images) | Both images built (not yet started and smoke-tested as containers) |

## Known issues / limitations
- The rate limiter runs in-process. Move it to a shared store (e.g. Redis) before running more than one API instance.
- On anonymous web page loads, session restore calls `/auth/refresh` and gets a 401, which shows as a console error. Planned fix: a non-sensitive "has session" hint cookie.
- No Content-Security-Policy yet. It needs nonce support in Next.js (other security headers are set).
- Mobile has no password change, account deletion or email-verification deep link yet (available on web).
- The local API port 8080 may be taken on some machines; run the API with `PORT=8088` and the web app with
  `POCKETWISE_API_URL=http://localhost:8088` (Playwright then needs only the web app on :3000).
- The mobile app has not yet been run on a physical device; no Maestro flows yet.
- Google/Apple sign-in not implemented (planned for phase 7; the data model allows a null password).
- Terms and Privacy Policy are draft placeholders that need legal review.
- Sentry is not wired up yet (`SENTRY_DSN` reserved).
- The Resend email adapter is not implemented yet (SMTP adapter only).
- Spring Boot warns that springdoc is enabled by default. It is explicitly disabled in the `prod` profile.

## Outstanding tasks for later phases
Household selector and notifications bell in the web header (these depend on phases 3 and 5).
Everything listed in [docs/development/ROADMAP.md](docs/development/ROADMAP.md) for phases 2–7.

## Technical decisions
See [docs/architecture/TECH_STACK.md](docs/architecture/TECH_STACK.md) (D1–D12). Phase 2 added D9–D12: embedded
recurrence with lazy idempotent occurrences, derived states and balances, conservative available-to-spend, and linked
payment transactions. Highlights: modular monolith;
Spring Boot 4.x; JWT + rotating refresh tokens; same-origin web proxy; mobile uses StyleSheet + tokens instead of
NativeWind; secondary text colour darkened for WCAG AA; VARCHAR + CHECK constraints instead of CHAR/enums.

## Next steps (Phase 3, Household & budgets)
1. Households, invitations and roles; add ownership checks to every phase 2 endpoint (with tests per endpoint).
2. Shared bills and transactions; private records never visible to other members.
3. Budgets (personal and household) and savings goals; planned contributions reduce available-to-spend.
4. Combined household dashboard and contribution calculator.
