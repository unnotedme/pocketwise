# Project Status

_Last updated: 2026-12-20_

## Current stage
**Phase 1, Milestone 1: Foundation.** Complete; see "Verification" below. Next up: **Phase 2: Personal budgeting.**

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

## Verification (run on 2026-12-20)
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
- The mobile app has been bundled but not yet run in a simulator or on a device; no Maestro flows yet.
- Google/Apple sign-in not implemented (planned for phase 7; the data model allows a null password).
- Terms and Privacy Policy are draft placeholders that need legal review.
- Sentry is not wired up yet (`SENTRY_DSN` reserved).
- The Resend email adapter is not implemented yet (SMTP adapter only).
- Spring Boot warns that springdoc is enabled by default. It is explicitly disabled in the `prod` profile.

## Outstanding tasks for later phases
Quick-add expense, household selector and notifications bell in the web header (these depend on phases 2, 3 and 5).
Everything listed in [docs/development/ROADMAP.md](docs/development/ROADMAP.md) for phases 2–7.

## Technical decisions
See [docs/architecture/TECH_STACK.md](docs/architecture/TECH_STACK.md) (D1–D8). Highlights: modular monolith;
Spring Boot 4.x; JWT + rotating refresh tokens; same-origin web proxy; mobile uses StyleSheet + tokens instead of
NativeWind; secondary text colour darkened for WCAG AA; VARCHAR + CHECK constraints instead of CHAR/enums.

## Next steps (Phase 2, Personal budgeting)
1. Recurrence engine (pure Java, exhaustive tests: month-end clamping, leap years, twice-monthly, timezones).
2. Categories (seeded defaults and custom), manual accounts.
3. Transactions CRUD with filtering and pagination; quick-add on web and mobile.
4. Income sources, payday occurrences and confirmation.
5. Bills, occurrences, status transitions and payments.
6. Dashboard aggregation (honest balances, available-to-spend with explanation) and calendar.
