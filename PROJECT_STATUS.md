# Project Status

_Last updated: 2026-12-31_

## Current stage
**Phase 8: Money tools** is complete. Phases 1–8 are merged into `develop` and `main` on GitHub at
https://github.com/unnotedme/pocketwise with CI passing. The beta itself has not started: it needs a deployed staging environment, a legal privacy review and the other gates in
[BETA_PROGRAM.md](docs/product/BETA_PROGRAM.md).

## Real Canadian banks (branch `feature/canadian-banks`)
- Fixed: Plaid's sign-in window could not be clicked, because our own dialog stayed on top of the page. The dialog now
  steps aside and returns afterwards (`e2e/plaid-window.spec.ts`, with a stand-in window).
- Fixed: Plaid returns no transactions in the first seconds after connecting, and we waited up to 6 hours to ask again.
  We now check every 30 seconds for 15 minutes, and the page says transactions are on their way.
- Added: AWS KMS encryption of bank tokens, which Plaid production requires; Terraform permissions and settings for it.
- Added: `scripts/check-canadian-banks.py`, which asks Plaid whether it covers the major Canadian banks.
- Checked 2026-12-31: API **265 tests passed**; web 50 unit tests, lint, tsc and production build clean; Playwright 19
  passed, 5 skipped (desktop-only).
- **Not verified**: real Plaid (sandbox or production), real AWS KMS, and which Canadian banks are covered. No Plaid or
  AWS account was available. Terraform changes were not validated (Terraform isn't installed here).

## Staying signed in after a fast reload (merged into `develop`)
- Reloading a page before it finished loading signed you out: the browser never stored the new refresh cookie, and
  `SessionService.rotate` treated the old one as stolen. Two tabs refreshing together could do the same.
- A token rotated less than 30 s ago (`POCKETWISE_REFRESH_ROTATION_GRACE`, at most 5 min, `PT0S` = off) now gets the
  replacement that was already issued, never a second live token. After the window, reuse still revokes the family
  and writes `REFRESH_TOKEN_REUSE_DETECTED`.
- No grace after logout, a password change or family revocation. Logout now ends the whole login, including a
  replacement the browser never received.
- Verified 2026-12-31: API **259 tests passed** (11 in `RefreshRotationIntegrationTest`); web 50 unit tests, lint, tsc
  and production build clean; Playwright 15 passed, 5 skipped (desktop-only), including the new `session.spec.ts`,
  which fails with the grace window turned off.
- Limit: if the response is lost and the next visit is more than 30 s later, you still have to sign in again.

## Cleaner look for the web app (merged into `develop`)
- White pages with a warm off-white sidebar, neutral greys, hairlines instead of shadowed cards; green only as an accent.
- Sidebar grouped into Money, Planning and You; it stays in place while the page scrolls.
- Lists are plain rows. Bills, income sources and accounts moved from cards to rows with icon buttons (each has an
  accessible name). Filters on Transactions fit one line. Budgets and savings goals keep their tiles.
- Controls are compact with a mouse and full size on touch screens.
- The shared colour tokens changed, so the mobile app picks up the new neutrals; its layout is unchanged and it has
  not been looked at in the simulator since. README and showcase screenshots still show the old look.

## Phase 8: Money tools (completed features)
- **Category rules**: “when the description contains *sobeys*, use Groceries”. Applied to transactions you add,
  import or sync (the rule beats the bank's category); optionally to existing uncategorized ones. Web: Transactions →
  Category rules.
- **Import a bank statement** (CSV, OFX, QFX): detects the layouts Canadian banks export (with or without a header,
  one signed amount or separate money out / money in columns, month-first or day-first dates, decimal commas, French
  month names). A preview saves nothing, lets you fix the columns, flags lines imported before and likely duplicates,
  and suggests categories; then import and undo. Bank-connected accounts are refused. Web: Transactions → Import.
- **Bill suggestions**: repeating charges (weekly to yearly, utility amounts may vary, shopping trips don't count)
  shown on Bills as “Looks like a regular bill”, with a pre-filled Add as bill and “Not a bill”.
- **Plan ahead** (forecast): your balance day by day for 30–90 days from bills, pay, planned savings, likely bills and
  optionally your usual everyday spending; lowest point before payday; a calm heads-up if it could go below $0.
  Keyboard-navigable chart with a table view. Dashboard card.
- **Can I afford this?**: the forecast with and without a purchase: comfortable, tight, possible if savings wait,
  or not quite yet, with the payday that would make it fit and the effect on available to spend.
- **Household settle-up**: who owes whom for shared spending, split equally between the people in the household at
  the time; suggested payments; record and remove payments (Pocketwise records them, it moves no money).

### Verification (Phase 8, run 2026-12-23)
- API: **249 tests passed**, 0 failures (new: statement parser 10, import 4, category rules 4, bill detection 5 + 1,
  forecast and afford 4, settle-up 2).
- Packages: types 14, validation 29, api-client 12 passed; tsc and lint clean across the workspace.
- Web: 50 unit tests passed; production build succeeded. Playwright against the live stack: **11 passed, 5 skipped**
  (desktop-only flows on the mobile project), including a new import/rules/undo/afford test, and the axe WCAG 2.2 AA
  scan now covers Import, Category rules and Plan ahead.
- Mobile: 25 tests passed; tsc clean (no mobile changes).
- Checked by hand in the browser against the running API with seeded data: forecast numbers, afford check, bill
  suggestions → Add as bill, CSV import with rule suggestions, duplicate flag and undo, settle-up and recording a
  payment. Two bugs found this way were fixed (duplicates against transactions with no account; the page scrolling
  sideways on wide tables).

### Phase 8 known gaps
- **Not in the mobile app yet**: all six tools are API + web only.
- Bill detection and the everyday-spending estimate are heuristics; they're labelled as estimates.
- The forecast uses one currency (your default) and only accounts counted in available to spend.
- Settle-up splits shared spending equally; it doesn't use the contribution calculator's income or custom splits.
- Statement import has been tested with sample files shaped like RBC, TD, Scotiabank, Tangerine and BMO exports,
  not with real downloads from every bank.

## Phase 7: Beta readiness (completed features)
- **Sign in with Google or Apple** (API + web). ID tokens verified against the providers' keys (signature, issuer,
  audience, expiry, nonce); accounts link by provider subject; verified emails link existing accounts; an account
  whose email was never confirmed loses its password and sessions when linked. Buttons appear only when client IDs
  are configured. Password-less accounts delete with a typed DELETE and see how to add a password.
- **Download my data**: `GET /api/v1/users/me/export` and Settings → Your data.
- **Security hardening**: Content Security Policy and HSTS on the web app; Dependabot.
- **Reviews**: [security review](docs/security/SECURITY_REVIEW.md) and a PIPEDA self-assessment in
  [PRIVACY_AND_COMPLIANCE.md](docs/product/PRIVACY_AND_COMPLIANCE.md). **Neither is an audit or legal advice.**
- **Infrastructure**: [Terraform for AWS ca-central-1](infrastructure/terraform/README.md).
- **Beta plan**: [BETA_PROGRAM.md](docs/product/BETA_PROGRAM.md).

### Verification (Phase 7, run 2026-12-21, final for phases 5–7)
- API: **219 tests passed**, 0 failures (includes 7 social sign-in tests against a local key server and the export test).
- Packages: types 13, validation 27, design-tokens 26, api-client 12 passed; tsc clean.
- Web: 43 unit tests passed; lint and tsc clean; production build succeeded. Playwright: 10 passed, 4 skipped
  (desktop-only flows on the mobile project), with the CSP on; no CSP violations in the browser console.
- Mobile: 25 tests passed; tsc and lint clean; iOS bundle 1471 modules.
- Live dev stack: V6 migration applied; `/auth/providers` and `/users/me/export` checked against the running API.
- `pnpm audit --prod`: 8 moderate advisories, all in mobile build/test tooling (see security review finding 6).

### Phase 7 known gaps
- **Google/Apple sign-in is not in the mobile app** (needs native modules and provider setup); the API accepts the
  tokens the native SDKs produce, including Apple's hashed nonce.
- **Apple sign-in is not tested against the real service**: no client ID. Tests use a local key server.
  Google sign-up worked with a real account on localhost on 2026-12-31, after we fixed a `Referrer-Policy` that would have blocked Google's button; setup steps are in
  [SOCIAL_SIGN_IN.md](docs/development/SOCIAL_SIGN_IN.md).
- **Terraform has not been validated, planned or applied** (Terraform isn't installed in this environment).
- Open security findings: per-instance rate limiter
  (API pinned to 1 instance), `'unsafe-inline'` scripts in the CSP, no MFA.
- No penetration test, no lawyer review, no manual screen-reader pass.

## Phase 6: Reports, mobile parity and quality (completed features)
- **Reports API** `GET /api/v1/reports?month=YYYY-MM&months=1..24`: monthly income and spending (refunds net out,
  partial month flagged), spending by category with percentages, trends for the top 5 categories, and personal vs
  shared (household total only shared spending, never another member's private spending). One currency; other
  currencies are flagged, not converted.
- **Web Reports page** with accessible SVG charts (see [ACCESSIBILITY.md](docs/development/ACCESSIBILITY.md)).
- **Mobile**: new Plan tab (budgets in words, add to savings goals), Accounts (add manually), Reports (all numbers
  in text), and edit/delete for your own transactions (bank amounts stay as reported).
- **Accessibility**: axe WCAG 2.2 A/AA scan of 12 screens in Playwright, now 0 violations (2 real issues fixed).
- **Performance** notes and measurements: [PERFORMANCE.md](docs/development/PERFORMANCE.md).
- **Maestro** flows in `apps/mobile/.maestro` (sign in → plan → reports → accounts; quick add).

### Verification (Phase 6, run 2026-12-20)
- API: `ReportIntegrationTest` 5/5 passed.
- Packages: design-tokens 26, types 13, api-client 10 passed; tsc clean.
- Web: 40 unit tests passed; lint, tsc, production build clean. Playwright: 10 passed, 4 skipped (desktop-only flows
  on the mobile project), including the new reports flow and the axe scan on desktop and mobile.
- Mobile: 25 tests passed; tsc and lint clean; iOS bundle built (1471 modules).
- Reports page looked at in the browser at desktop and 375 px widths with sample data.

### Phase 6 known gaps
- **Mobile parity is for daily use, not setup.** Mobile can't yet create or edit bills, income sources, budgets,
  savings goals or categories, or link a bank; those screens point to the web app.
- **Maestro flows have not been run**: Maestro isn't installed on this machine.
- **No manual screen-reader pass** yet (VoiceOver/TalkBack); automated checks only.
- Performance numbers come from a small local data set; no load test yet.
- Mobile Jest needs `--forceExit` locally: something keeps a handle open after the suites finish (tests pass).

## Phase 5: Reminders and notifications (completed features)
Setup, channels and what's verified: [docs/development/NOTIFICATIONS.md](docs/development/NOTIFICATIONS.md).

### API
- Flyway `V5__notifications`: `notifications` (unique per user and idempotency key), `notification_deliveries`
  (one per channel, retries), `notification_preferences` (overrides of the defaults), `notification_settings` (lead
  days, quiet hours), `push_subscriptions`.
- Reminder generator in each user's timezone: bills due within the lead time (autopay worded separately), bills
  still open after their due date (7 days, not autopay), payday, budgets nearing/over, bank connections needing
  sign-in. Calm wording, locale-formatted amounts; each user checked at most every 3 hours.
- Delivery worker: `SKIP LOCKED` lease, backoff 1 m / 5 m / 30 m / 2 h, `FAILED` after 5 attempts, quiet hours honoured,
  dead push targets removed.
- Channels: email (confirmed addresses only, settings link in every email), FCM HTTP v1, Web Push (RFC 8291 + VAPID,
  JDK crypto, allow-listed push services); Resend as an email provider.
- Endpoints: list, unread count, mark read / all read, preferences GET/PUT, push subscribe/unsubscribe, VAPID key.
  Account deletion erases all of it.

### Web
- Bell with unread count (in its accessible name) in the sidebar and mobile header; Notifications page (all/unread,
  open marks read, mark all read, calm empty state).
- Settings → Notifications: per-type channel table (unavailable channels disabled with an explanation), bill lead
  days, quiet hours, "Turn on for this browser" (permission asked only from a click) and a service worker that only
  opens app paths.

### Mobile
- Bell on the home screen, Notifications screen (opens the matching tab), Reminder settings (switches, lead days,
  quiet hours). Android registers its FCM token after an explicit tap; iPhone says push is coming soon. Signing out
  removes the device token; tapping a notification opens app paths only.

### Shared packages
- `types`: notification types, preferences, `relativeTime`. `api-client`: `notifications` namespace. `validation`:
  `notificationSettingsSchema`.

## Verification (Phase 5, run on 2026-12-20)
| Check | Result |
| --- | --- |
| API `./mvnw test` (JUnit 5 + Testcontainers PostgreSQL) | **206 passed**, 0 failed (31 new: 16 integration tests covering generation and idempotency, autopay and past-due wording, payday and budgets, the 3-hour visit rule, read state and ownership, preferences and validation, email only to confirmed addresses, quiet hours, backoff to `FAILED`, push registration incl. rejected endpoints, account deletion; 4 Web Push crypto incl. the RFC 8291 test vector; 4 FCM and 3 Resend against mock servers; 3 quiet-hours and 1 endpoint-allowlist unit tests) |
| `packages/*` Vitest + `tsc` | **74 passed**; types check clean |
| Web Vitest + RTL, `eslint`, `tsc --noEmit`, `next build` | **34 passed** (7 new); clean / succeeded |
| Mobile jest-expo + RNTL, `tsc`, `expo lint`, `expo export --platform ios` | **19 passed** (5 new); clean / bundle succeeded (1466 modules) |
| Playwright E2E against the live stack (desktop Chromium + Pixel 7) | **7 passed, 3 skipped**. New flow: a bill due tomorrow becomes a reminder within 30 s (dev interval), unread badge, mark all read, email unavailable until confirmed, lead days saved |
| Visual check (web) | Notifications page and settings reviewed with sample data (bill due tomorrow, autopay, still-open bill, budget at 88%) |
| FCM, Resend, real browser push delivery | **Not run** (no credentials; the test browser blocks notifications) |

Bugs found and fixed during verification: saving notification settings remounted the form and lost the "saved"
message; unavailable channels could still be ticked.

## Phase 4: Bank connectivity (completed features)
Setup and security model: [docs/development/BANK_CONNECTIVITY.md](docs/development/BANK_CONNECTIVITY.md).

### API
- Flyway `V4__bank_connectivity`: `financial_connections`, `webhook_events`; provider columns on accounts and
  transactions with dedup keys.
- Provider port (`BankDataProvider`) with a **development mock bank** (deterministic, labelled test data, refused
  under `prod`) and a **Plaid adapter** (Link token incl. update mode, public-token exchange, institution name,
  `/transactions/sync`, item removal, ES256 webhook verification, calm error mapping). Off by default.
- Access tokens sealed with AES-256-GCM bound to the connection, key ids for rotation; never returned or logged.
- Sync: per-connection lock, cursor saved after apply, restart on mid-pagination changes, pending→posted in place,
  single-match merge with manual entries, deleted imports never return, bank balances restated, category hints mapped
  to default categories, statuses ACTIVE / NEEDS_REAUTH / ERROR.
- Endpoints: status, link token, connect (verified email + consent), list, sync now (1-minute cooldown), reconnect,
  disconnect (keep or delete imported data; consent withdrawn), mock-only dev controls, public verified idempotent
  webhooks, optional 6-hourly scheduled sync. Audited (BANK_CONNECTED / RECONNECTED / DISCONNECTED / ACCESS_REVOKED).
- Bank fields on imported transactions are locked; linked balances can't be set by hand; account deletion revokes
  connections at the provider first.

### Web
- Accounts: "Connect a bank" (hidden when off, disabled until the email is confirmed), consent step, Plaid Link loaded
  on demand, labelled mock bank, connection cards (status, last sync, attention message, Sync now, Reconnect,
  Disconnect with keep/remove), "Linked to bank" accounts with "as of last sync" dates.
- Transactions: Pending and From bank / Confirmed by bank badges; locked bank fields with an explanation.
- Onboarding step 6 offers connecting a bank instead of typing a balance. Available to spend notes the sync time.

### Mobile
- Dashboard "Connected banks" card: last sync, test-data label, attention message, Sync now. Activity shows Pending
  and bank badges. Connecting/reconnecting is web-only for now.

### Shared packages
- `types`: bank status, connection, sync result, `syncedLabel`; `connectionId`/`availableBalance` on accounts,
  `fromBank`/`bankMatched` on transactions. `api-client`: `bank` namespace. `validation`: consent schemas.

## Verification (Phase 4, run on 2026-12-20)
| Check | Result |
| --- | --- |
| API `./mvnw test` (JUnit 5 + Testcontainers PostgreSQL) | **175 passed**, 0 failed (35 new: 12 mock-bank integration tests covering connect, consent and verified email, encrypted storage, balances, idempotent sync, pending→posted keeping user edits, manual-entry matching, locked fields, deleted imports, reconnect, disconnect keep/remove, ownership 404s, account deletion; 4 webhook tests for verification-first, duplicates, sync/revoke, unknown items; 5 cipher, 5 Plaid mapping/errors, 5 webhook signature, 4 startup-guard unit tests) |
| `packages/*` Vitest + `tsc` | **70 passed**; types check clean |
| Web Vitest + RTL | **27 passed** (6 new: consent required, mock labelled, hidden when off, disabled until verified, attention state, disconnect choice) |
| Web `eslint`, `tsc --noEmit`, `next build` | Clean / succeeded |
| Mobile jest-expo + RNTL | **14 passed** (3 new: bank status card) |
| Mobile `tsc`, `expo lint`, `expo export --platform ios` | Clean / bundle succeeded (1396 modules) |
| Playwright E2E against the live stack with the mock bank (desktop Chromium + Pixel 7) | **6 passed, 2 skipped** (single-run flows skip the mobile project). New flow: onboarding offers the bank but needs a confirmed email → consent → mock bank → accounts and badges → locked pending transaction → new activity posts pending items → "sign in again" and Reconnect → Disconnect keeping data |
| Visual check (web, mock bank) | Onboarding step 6, consent and mock dialogs, Accounts, Transactions and the dashboard reviewed; available-to-spend and the two-account total verified by hand |
| Plaid sandbox | **Not run** (no credentials) |

Bugs found and fixed during verification: account "as of" dates, invitation expiry dates and the sync time used the
UTC date (showing tomorrow on Halifax evenings); the account-deletion flow failed when the revoked connection was
written after the eraser had deleted it; Spring Boot 4 has no `RestClient.Builder` bean without its separate module.

## Phase 3: Household & budgets (completed features)

### API
- Flyway `V3__households_budgets_goals`: households, household_members, household_invitations, budgets,
  savings_goals, savings_contributions; `ownership` + `household_id` on transactions, bills and income sources.
- **Households:** create (verified email required), rename, close; one household per user; roles OWNER/MEMBER with
  at least one owner; invite by email (max 8 incl. pending, 14-day expiry, no token in the email); accept/decline by
  the verified invitee only; remove member, change role, leave (owner handover, last member closes it). Audited.
- **Privacy enforcement on every phase 2 resource:** records are private by default; shared records are read-only to
  other members, with account details withheld; 403 for members who can see a record, 404 for everyone else.
  `scope=MINE|HOUSEHOLD` on transactions, bills and bill occurrences.
- **Shared bills:** any member can pay; payments belong to the payer; a responsible member carries the bill in their
  available-to-spend.
- **Budgets:** monthly, personal or household, overall or per category; calm progress (on track / getting close / over).
- **Savings goals:** personal or household; contributions and withdrawals; suggested monthly amount for a target
  date. **Planned savings now reduce available-to-spend.**
- **Household summary** and **contribution calculator** (equal, by income, custom percentages, fixed amounts) with
  the arithmetic, cents allocated by largest remainder.
- Account deletion leaves the household first and reopens bills the deleted user had paid for others.

### Web
- Household page (start or join, invitations, members and roles, leave or close, summary, calculator), Budgets page,
  Savings goals page; all three are now in the nav.
- "Share with <household>" on transaction, bill and income forms; "Who usually pays it" for shared bills.
- Transactions and Bills: toggle between your own items and everything shared in the household; other members'
  shared transactions open as a read-only summary.

### Mobile
- Household tab (replaces the placeholder): confirm-email prompt, invitations, start a household, shared overview,
  household budgets and goals, equal and by-income splits.
- Quick Add can share an expense with the household (off by default).

### Shared packages
- `types`: Ownership, RecordScope, household, budget, goal and contribution types; sharing fields on phase 2 types.
- `validation`: household name, invite, budget, goal and goal-contribution schemas.
- `api-client`: `household`, `budgets` and `goals` namespaces; `scope` on bills and bill occurrences.

## Verification (Phase 3, run on 2026-12-20)
| Check | Result |
| --- | --- |
| API `./mvnw test` (JUnit 5 + Testcontainers PostgreSQL) | **140 passed**, 0 failed (41 new: 25 household integration tests covering membership, privacy per endpoint, shared bills, budgets, goals and the calculator; 16 allocation, monthly-equivalent and calculator unit tests) |
| `packages/*` Vitest + `tsc` | **68 passed**; types check clean |
| Web Vitest + RTL | **21 passed** (5 new: share checkbox, calculator, progress bar) |
| Web `eslint`, `tsc --noEmit`, `next build` | Clean / succeeded (Budgets, Household and Savings routes now real pages) |
| Mobile jest-expo + RNTL | **11 passed** (4 new: household tab, sharing from Quick Add) |
| Mobile `tsc`, `expo lint`, `expo export --platform ios` | Clean / bundle succeeded |
| Playwright E2E against the live stack (desktop Chromium + Pixel 7) | **5 passed, 1 skipped** (the two-person household flow runs on desktop only): register and confirm two users via Mailpit → create household → invite → accept → private and shared expenses and a shared bill → the other member sees only shared items, read-only → calculator splits $90 into $45 / $45 |
| Visual check with the seeded household (web) | Household summary, calculator (equal and by income), budgets and goals reviewed; totals verified by hand |

Bugs found and fixed during verification: calculator results showed a doubled percent sign; header buttons wrapped
next to long page descriptions; the seed script filed the demo groceries under the Utilities category.

## Phase 3 known gaps / limitations
- **Mobile:** inviting, removing members, roles, leaving, budgets and goals editing, custom-percentage and fixed
  splits, and sharing bills or income are web-only for now. Mobile changes weren't run in the simulator this phase
  (unit tests and the iOS bundle only).
- Splitting a single transaction between members (`transaction_splits`) is deferred; whole transactions are shared.
- No household-scoped calendar yet; the calendar shows your own bills plus shared bills you're responsible for.
- Budgets are monthly only; no rollover, and the "Reports" half of the old "Budgets & Reports" item moves to phase 6.
- Invitations are emailed through the dev mail catcher only; no in-app notification until phase 5.
- Household goals don't reduce anyone's available-to-spend (by design, D18); only personal plans do.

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
3. `python3 scripts/seed-dev-data.py` creates a demo user and a partner in a shared household "Maple Street",
   with sample data (local APIs and Mailpit only).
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
- Bank: Plaid untested against the real sandbox; Plaid production needs a Plaid account and an AWS KMS key; no mobile connect flow; no
  OAuth-institution redirect page; imported transactions stay locked after disconnecting; bank transactions aren't yet
  matched to bills or income (bills aren't marked paid automatically). See BANK_CONNECTIVITY.md.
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
Notifications bell in the web header (phase 5). A household selector isn't needed while users have one household (A1).
Everything listed in [docs/development/ROADMAP.md](docs/development/ROADMAP.md) for phases 2–7.

## Technical decisions
See [docs/architecture/TECH_STACK.md](docs/architecture/TECH_STACK.md) (D1–D23). Phase 4 added D19–D23: bank
linking behind a provider port and off by default, per-connection sealed tokens with rotating keys, the bank's balance
as the truth for linked accounts, dedup that respects user edits, and webhooks as hints only. Phase 3 added D13–D18: records
belong to people while plans can belong to a household, clean leaving, token-free invitations, any member pays a
shared bill with one responsible member, household budgets on default categories, and planned savings plus a
stateless calculator. Phase 2 added D9–D12: embedded
recurrence with lazy idempotent occurrences, derived states and balances, conservative available-to-spend, and linked
payment transactions. Highlights: modular monolith;
Spring Boot 4.x; JWT + rotating refresh tokens; same-origin web proxy; mobile uses StyleSheet + tokens instead of
NativeWind; secondary text colour darkened for WCAG AA; VARCHAR + CHECK constraints instead of CHAR/enums.

## Next steps
1. Run the Plaid adapter against the real Plaid sandbox with sandbox keys.
2. Phase 5 (Automation): notifications model, preferences, timezone-aware idempotent scheduler, Resend email, FCM,
   Web Push, retries; matching bank transactions to bills and income is a good candidate alongside.
