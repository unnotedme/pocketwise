# Technology Stack

Versions are pinned in each package manifest; this file records *why*.

| Layer | Choice | Notes |
| --- | --- | --- |
| Monorepo | pnpm workspaces (`node-linker=hoisted`) | Hoisted layout is what Expo/Metro supports best in monorepos. |
| Web | Next.js 16 (App Router), React 19, TypeScript strict | Rewrites `/api/v1/*` to the API → same-origin cookies. |
| Web styling | Tailwind CSS v4 + tokens from `@pocketwise/design-tokens` | Tokens exposed as CSS variables via `@theme`. |
| Web components | shadcn/ui patterns (Radix primitives, `class-variance-authority`, `tailwind-merge`) | Components live in `apps/web/src/components/ui`, owned by us. |
| Charts | Recharts | Every chart gets a text/table alternative. |
| Forms | React Hook Form + Zod (`@pocketwise/validation`) | Same schemas on web and mobile. |
| Data fetching | TanStack Query v5 | |
| Mobile | Expo (SDK 58), Expo Router, React Native, TypeScript strict | |
| Mobile styling | `StyleSheet` + typed theme generated from design tokens | See decision D3. |
| Mobile secure storage | `expo-secure-store` | Refresh token only. |
| Backend | Java 21 language level (runs on JDK 21–25), Spring Boot 4.2, Spring Security, Spring Data JPA/Hibernate, Bean Validation, Maven | |
| API docs | springdoc-openapi 3 (`/swagger-ui.html`, `/v3/api-docs`) | Disabled in prod by default. |
| Auth tokens | Spring Security OAuth2 Resource Server + Nimbus JOSE (HS256) | No hand-rolled JWT parsing. |
| Database | PostgreSQL 17, Flyway | `ddl-auto=validate` everywhere; Flyway owns the schema. |
| Email (dev) | Mailpit via SMTP | UI at http://localhost:8025. |
| Tests (API) | JUnit 5, Mockito, Spring Boot Test, Testcontainers (PostgreSQL) | |
| Tests (web) | Vitest, React Testing Library, Playwright | |
| Tests (mobile) | jest-expo + React Native Testing Library; Maestro flows | |
| CI | GitHub Actions | |
| Containers | Docker, Docker Compose | |
| Monitoring | Sentry (planned, env-gated) | |

## Decisions

**D1 — Modular monolith.** One API deployable; modules separated by package. Revisit only
if a module has a genuinely different scaling or compliance profile (bank sync is the most
likely candidate).

**D2 — HS256 JWT access tokens + rotating opaque refresh tokens.** Simple to operate with
one API. Move to asymmetric keys (RS256/EdDSA with JWKS) if other services need to verify
tokens. A just-rotated refresh token is tolerated for 30 s and yields the same replacement (derived with a server key),
rather than a second live token, so reuse detection keeps working after the window.

**D3 — Mobile styling without NativeWind (for now).** NativeWind's stable line targets
Tailwind v3 while the web uses Tailwind v4; mixing majors in one workspace adds fragile
build config. The mobile app uses `StyleSheet` with a theme object generated from the same
design tokens, so colors/spacing/radii stay in sync. Revisit when NativeWind v5 (Tailwind v4)
is stable.

**D4 — Shared packages ship TypeScript source.** `@pocketwise/*` packages export `src/`
directly; Next.js (`transpilePackages`) and Metro compile them. No separate build step.

**D5 — Spring Boot 4.x.** Spring Boot 3.5 open-source support ended in 2026; 4.x is the
supported line and runs on JDK 25 (the version installed for development).

**D6 — Mailpit for dev email.** Verification/reset links are delivered to a local inbox
rather than logged, so tokens never appear in logs.

**D7 — Accessible secondary text colour.** The suggested `#758078` measures 3.79:1 on the ivory background,
below WCAG AA's 4.5:1 for body text. Secondary text uses `#5F6B63` (5.14:1). Error text uses a darker
`dangerStrong` (`#A4504B`, 5.49:1); the softer `danger` (`#C66D68`, 3.63:1) is kept for borders and fills only.
`packages/design-tokens/src/tokens.test.ts` enforces these ratios.

**D8 — Same-origin web API.** Next.js rewrites `/api/v1/*` to the API, so the refresh cookie stays first-party and
CORS stays strict. Cookie-authenticated refresh/logout calls must also send `X-Pocketwise-Client`, which a
cross-site form cannot do.

**D9 — Embedded recurrence, lazy idempotent occurrences.** Schedules live in `recurrence_*` columns on bills and
income sources (one rule per owner, no orphans). Occurrences are generated on read for the requested window with
`ON CONFLICT DO NOTHING`; there is no background generator to fail or double-run. Month-based schedules compute each
date from the anchor month and clamp the day (31 → last day), so a Jan 31 bill lands on Feb 28/29 and back on Mar 31.

**D10 — Derived states and balances.** `DUE`/`OVERDUE` bill states and account balances are computed at read time
from stored facts (dates, payments, transactions) in the user's timezone. Nothing can drift out of sync and no
nightly job is required. Revisit balance computation if per-account transaction counts get large (add a snapshot).

**D11 — Available-to-spend is conservative by construction.** Only money already in included accounts counts;
expected income is never added; bills due before the next payday (and recent overdue bills) are subtracted. Every
term is returned by the API and shown in a "How is this calculated?" panel. No currency conversion: other
currencies are excluded and flagged.

**D12 — Bill payments and paydays create linked transactions.** So balances stay correct without double entry.
The link is enforced both ways: deleting the transaction undoes the payment (synchronous domain event inside the
same DB transaction), and a linked transaction's amount/direction can't be edited separately. Users can opt out
("I already recorded it") to avoid double counting.

**D13 — Records belong to people; plans can belong to a household.** Transactions, bills and income sources always
have one owner and are `PRIVATE` or `SHARED` with the owner's household. Shared records are read-only to other members
and hide account details. Budgets and savings goals are owned by a person *or* a household, and any member can edit a
household plan. The household for sharing is always resolved from the caller's membership on the server.

**D14 — Leaving is clean.** When a member leaves, is removed or deletes their account, their shared records become
private again and shared bills they were responsible for revert to the owner. The longest-standing member is promoted
if no owner remains; the last member leaving closes the household (soft delete, invitations revoked, plans archived).

**D15 — Invitations without tokens.** An invite is bound to an email address and accepted by the signed-in user whose
*verified* email matches (PRD A4). The email only links to the household page, so a forwarded email grants nothing.

**D16 — Anyone can pay a shared bill; one person is responsible.** Payments belong to whoever paid them (their account,
their transaction, shared). `responsible_user_id` decides whose available-to-spend sets the bill aside, so shared bills
are never subtracted twice. Only the bill's owner can change its amount or skip it.

**D17 — Household budgets track shared spending in default categories.** Custom categories are personal, so a
household budget may only use system categories, and it counts members' shared debits minus shared refunds.

**D18 — Planned savings and a stateless calculator.** Available-to-spend subtracts, per personal goal, what's left of
this month's planned contribution (capped at what the goal still needs). Household goals aren't subtracted from anyone.
The contribution calculator stores nothing: it shows the split with its arithmetic, and couples agree on it themselves.

**D19 — Bank linking is behind a provider port and off by default.** `pocketwise.bank.provider` is `none`, `mock` or
`plaid`. The mock is deterministic, labelled as test data in every screen and refused under the `prod` profile; Plaid
production refuses to start without managed keys. Bank connectivity is never required for any feature.

**D20 — Provider tokens are sealed per connection with a rotating local key until KMS exists.** AES-256-GCM with the
connection id as associated data (a token copied to another row won't decrypt), key id stored per row. The `kms`
cipher (direct AWS KMS encryption, connection id as encryption context) replaces the local key for real banks.

**D21 — The bank's balance is the truth for linked accounts.** Each sync restates the balance from the bank; imported
transactions are excluded from the balance arithmetic so nothing is counted twice. Unconfirmed manual entries from the
last week still count, so a payment the user just recorded isn't forgotten.

**D22 — Deduplicate rather than duplicate, and respect the user's edits.** Unique (account, provider id) including
deleted rows; pending→posted in place; a single unambiguous match with a manual entry is merged; bank-owned fields
(amount, date, direction, account) are locked, the rest stays the user's.

**D23 — Webhooks are hints, not data.** A verified webhook only triggers a sync (or a status change); the data always
comes from the provider API with our cursor, so a missed, repeated or reordered webhook can't corrupt anything.

**D24 — Notifications are an outbox.** A reminder is written once per (user, idempotency key) and each external
channel gets its own delivery row, claimed with `FOR UPDATE SKIP LOCKED` and a lease. Generation, delivery and
retries are independent, so a slow email provider never delays the in-app list and restarts never double-send.

**D25 — Push without vendor SDKs on the server.** FCM HTTP v1 is called directly (service-account JWT via Nimbus) and
Web Push is encrypted with JDK crypto (RFC 8291/8292), avoiding the Firebase Admin SDK and Bouncy Castle. The RFC test
vector is part of the test suite.

**D26 — Reminders respect the person.** Quiet hours delay everything but the in-app list, email needs a confirmed
address, push needs an explicit opt-in from a click, and the wording never shames. iPhone push is reported as
unavailable rather than faked until the Firebase iOS SDK (or an APNs adapter) is added.

**D27 — Charts without a chart library.** Reports are plain SVG with a table view and keyboard tooltips; series colours
come from a validated `chartSeries` token. Smaller bundle, and accessibility we control.

**D28 — Social sign-in by ID token, no OAuth client secret on the server.** Clients obtain the provider's signed ID token
(Google Identity Services, Sign in with Apple JS) and the API verifies it against the provider's published keys. Linking
is by provider subject; emails only link when the provider says they're verified.

**D29 — Infrastructure as Terraform on AWS ca-central-1.** ECS Fargate behind an ALB with WAF, private RDS, KMS and
Secrets Manager: managed services, Canadian residency, nothing exposed except the load balancer.
