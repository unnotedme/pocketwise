# API Specification

Base URL: `/api/v1` · JSON · Auth: `Authorization: Bearer <accessToken>` unless marked public.
Live OpenAPI: `http://localhost:8080/swagger-ui.html` (dev profile; use the port the API runs on).

## Conventions

- **Errors:** RFC 9457 problem details with `code` and optional `errors[]` (see SYSTEM_ARCHITECTURE §2).
- **Pagination:** `?page=0&size=25&sort=transactionDate,desc` → `{ items, page, size, totalItems, totalPages }`. Max `size` 100.
- **Money:** `{ "amount": "12.34", "currency": "CAD" }` — amount is a decimal **string**.
- **Dates:** `YYYY-MM-DD` for calendar dates, ISO-8601 UTC for instants.
- **Idempotency:** the `Idempotency-Key` header is allowed by CORS but **not yet enforced** (planned with bank sync, phase 4).
  Schedule generation is idempotent by design (`UNIQUE(source, date)` + `ON CONFLICT DO NOTHING`).
- **Status codes:** 200, 201 (+`Location`), 204, 400 validation, 401 unauthenticated,
  403 forbidden, 404 not found / not visible, 409 conflict, 422 business rule, 429 rate limited.
  Resources the caller cannot see return **404**, not 403, to avoid leaking existence.

## Implemented — Milestone 1

### Auth (public)
| Method | Path | Body | Response |
| --- | --- | --- | --- |
| POST | `/auth/register` | `{email, password, displayName, acceptTerms, timezone?, currency?}` | 201 `AuthResponse` |
| POST | `/auth/login` | `{email, password}` | 200 `AuthResponse` · 401 `INVALID_CREDENTIALS` |
| POST | `/auth/refresh` | `{refreshToken?}` (mobile) or cookie (web) | 200 `AuthResponse` · 401 `SESSION_EXPIRED`. Safe to retry with the same token for 30 s |
| POST | `/auth/logout` | `{refreshToken?}` or cookie | 204 |
| POST | `/auth/verify-email` | `{token}` | 204 |
| POST | `/auth/resend-verification` | — (authenticated) | 202 |
| POST | `/auth/forgot-password` | `{email}` | 202 (always, to prevent enumeration) |
| POST | `/auth/reset-password` | `{token, newPassword}` | 204 |

`AuthResponse`:
```json
{ "accessToken": "…", "tokenType": "Bearer", "expiresIn": 900,
  "refreshToken": "… (only when X-Client-Type: mobile)",
  "user": { "id": "…", "email": "…", "displayName": "…", "emailVerified": false,
            "defaultCurrency": "CAD", "timezone": "America/Halifax", "locale": "en-CA",
            "budgetingMode": "PERSONAL", "onboardingCompleted": false } }
```
Web clients receive the refresh token as an `HttpOnly` cookie `pw_refresh` (path `/api/v1/auth`).

### Users
| Method | Path | Notes |
| --- | --- | --- |
| GET | `/users/me` | Current profile |
| PATCH | `/users/me` | `{displayName?, defaultCurrency?, timezone?, locale?, budgetingMode?}` |
| POST | `/users/me/onboarding/complete` | Marks onboarding complete |
| PUT | `/users/me/password` | `{currentPassword, newPassword}` — revokes other sessions |
| DELETE | `/users/me` | `{password}`, or `{confirmation: "DELETE"}` for accounts without a password — deletes account (see DATABASE_DESIGN retention) |
| GET | `/users/me/consents` | Current consent state |
| POST | `/users/me/consents` | `{type, granted, version}` |

### Meta (public)
| GET | `/meta/currencies` | Supported ISO currencies |
| GET | `/meta/timezones` | IANA timezones (Canada first) |
| GET | `/actuator/health` | Liveness/readiness (outside `/api/v1`) |

## Implemented — Phase 2 (personal budgeting)

All resources are scoped to the caller; another user's ids return **404**. Amounts in requests and responses
are decimal strings with at most 2 decimals (max `9999999999.99`); amounts are never converted between currencies.

### Categories
| Method | Path | Notes |
| --- | --- | --- |
| GET | `/categories` | System defaults (15 expense, 5 income; fixed UUIDs) + caller's own, incl. archived |
| POST | `/categories` | `{name, kind: EXPENSE\|INCOME, icon?, color?}` · 409 `ALREADY_EXISTS` for a duplicate active name |
| PATCH | `/categories/{id}` | `{name?, icon?, color?, archived?}` · system categories → 422 |

### Accounts (manual)
| Method | Path | Notes |
| --- | --- | --- |
| GET | `/accounts` | Includes computed `currentBalance` (signed; liabilities negative), `liability`, `balanceStatedAt` |
| POST | `/accounts` | `{name, type, currency, currentBalance, institutionName?, mask? (last 4 digits only), includeInAvailable?}` |
| PATCH | `/accounts/{id}` | `{name?, type?, institutionName?, mask?, includeInAvailable?, archived?}` (currency is fixed) |
| PUT | `/accounts/{id}/balance` | `{currentBalance}` restates the balance **as of now** |

Balance = stated balance + transactions dated after the statement date + same-day transactions recorded after it.
Credits add; debits and outgoing transfers subtract; incoming transfers add.

### Transactions
| Method | Path | Notes |
| --- | --- | --- |
| GET | `/transactions` | `from,to,accountId,categoryId,direction,q,uncategorized,page,size(≤100)` → `Page<Transaction>`, newest first |
| POST | `/transactions` | `{amount, description, direction=DEBIT, transactionDate=today, accountId?, transferAccountId?, categoryId?, paymentMethod?, notes?}` |
| GET / PUT / DELETE | `/transactions/{id}` | Delete is soft. Deleting a bill-payment/payday transaction also undoes the payment/confirmation |

Rules: `DEBIT` needs an expense category (or none); `CREDIT` may use an expense category (a refund) or an income
category; `TRANSFER` needs two different accounts and no category. Transactions created from a bill payment or
payday carry `link` and cannot change amount or direction.

### Income
| Method | Path | Notes |
| --- | --- | --- |
| GET / POST | `/income-sources` | `{name, type, amount, amountBasis: NET\|GROSS, schedule, accountId?, categoryId?, active?, notes?}` |
| PUT / DELETE | `/income-sources/{id}` | Schedule/amount edits regenerate unsettled future paydays; received history is kept |
| GET | `/income-occurrences?from&to` | ≤ 400 days. Generated lazily and idempotently. `late` = expected date passed, not confirmed |
| POST | `/income-occurrences/{id}/receive` | `{amount, receivedOn, accountId?, recordTransaction=true}` → records a CREDIT transaction |
| POST | `/income-occurrences/{id}/miss` · `/reset` | Mark as not arrived; undo (also removes the recorded transaction) |

### Bills
| Method | Path | Notes |
| --- | --- | --- |
| GET / POST | `/bills` | `{name, amount, schedule, categoryId?, accountId?, autopay?, reminderDaysBefore?, notes?}` |
| PUT / DELETE | `/bills/{id}` | Delete removes unpaid occurrences; paid history is kept |
| POST | `/bills/{id}/cancel` · `/reactivate` | Stop / resume generating occurrences |
| GET | `/bill-occurrences?from&to` | ≤ 400 days, with `paidAmount`, `remainingAmount`, `payments[]` |
| PATCH | `/bill-occurrences/{id}` | `{amount}` for one occurrence (variable bills) |
| POST | `/bill-occurrences/{id}/payments` | `{amount, paidOn, accountId?, recordTransaction=true}`; partial payments allowed; PAID when total ≥ amount |
| POST | `/bill-occurrences/{id}/skip` · `/unskip` | Only when nothing has been paid |
| DELETE | `/bill-payments/{id}` | Undo a payment (and its recorded transaction) |

Occurrence `status` on the wire: `UPCOMING`, `DUE` (today), `OVERDUE` (past, unpaid), `PAID`, `SKIPPED`. `DUE` and
`OVERDUE` are derived from the user's local date, never stored.

`schedule`: `{frequency: ONCE|WEEKLY|BIWEEKLY|TWICE_MONTHLY|MONTHLY|QUARTERLY|ANNUALLY|IRREGULAR, interval?, startDate,
dayOfMonth? (1–31, 31 = last day), secondDayOfMonth?, endDate?}`. `IRREGULAR` generates no occurrences.

### Dashboard & calendar
| Method | Path | Notes |
| --- | --- | --- |
| GET | `/dashboard` | Setup flags, balances, available-to-spend (with every term), month totals, spending by category, upcoming bills (14 days), expected income (30 days), recent transactions |
| GET | `/calendar?from&to` | ≤ 62 days: bill and income occurrences plus daily spent/received totals |

**Available to spend** = balance of non-archived accounts marked "include" (default currency only)
− unpaid remaining amounts of bills due on or before `billsThrough` (overdue bills from the last 90 days included)
− planned savings (what's left of this month's plan for your personal savings goals). `billsThrough` is the day before the next expected payday, else month end.
Expected income is never added. `amount` is `null` when no account counts toward it.

## Implemented — Phase 3 (household & budgets)

All under `/api/v1`, authenticated. A member who can see a record but may not change it gets **403**; anyone who
can't see it gets **404**, so record ids never leak across households.

### Sharing on phase 2 records
- Transactions, bills and income sources accept and return `ownership`: `PRIVATE` (default) or `SHARED`. Omitting
  it on update keeps the current value. Sharing needs a household (`400`); the household is always taken from the
  caller's membership, never from the request. Transfers can't be shared.
- Responses add `ownerUserId`, and for viewers other than the owner `editable: false`; account ids, payment method
  and bill/payday links are withheld from them. Transactions add `ownerName` and `categoryName`.
- `GET /transactions?scope=MINE|HOUSEHOLD`, `GET /bills?scope=`, `GET /bill-occurrences?scope=`: `MINE` (default) is
  what you own, plus (for bill occurrences) shared bills you're responsible for; `HOUSEHOLD` is everything shared in
  your household.
- Bills: `responsibleUserId` (shared bills only, must be an active member; defaults to the owner). Any member may
  `POST /bill-occurrences/{id}/payments`; the payment's transaction belongs to the payer and is shared. Only the
  payer can undo a payment; only the owner can skip, change the amount or edit the bill. Payments return `paidByUserId`.

### Household
| Method | Path | Notes |
| --- | --- | --- |
| GET | `/household` | `{ household \| null, invitations, emailVerified }`; invitations listed only for a verified email |
| POST | `/household` | `{ name }`; needs a verified email and no current household (`409`) |
| PATCH / DELETE | `/household` | Rename / close for everyone (owners only) |
| POST | `/household/leave` | Shared records become private; last owner leaving promotes the longest-standing member |
| POST | `/household/invitations` | `{ email }` (owners). Max 8 members incl. pending invites. Re-inviting keeps an open invite |
| DELETE | `/household/invitations/{id}` | Revoke |
| POST | `/household-invitations/{id}/accept` \| `/decline` | Only the invitee (matched on verified email). Expire after 14 days |
| DELETE | `/household/members/{userId}` | Owners |
| PUT | `/household/members/{userId}/role` | `{ role: OWNER\|MEMBER }`; at least one owner must remain |
| GET | `/household/summary` | Shared spending (debits − refunds) by member, shared bills (monthly equivalent, this month, paid), each member's shared income, upcoming shared bills, household budgets and goals, recent shared transactions |
| POST | `/household/contributions` | Stateless calculator, see below |

Every change returns the new `GET /household` body. Invitation emails contain no token: they link to the
household page, where the signed-in invitee accepts.

**Contribution calculator.** `{ method: EQUAL|INCOME|PERCENT|FIXED, total?, basis?: NET|GROSS, shares?: [{userId, value}] }`.
`total` defaults to the monthly cost of active shared bills. `INCOME` splits by the monthly equivalent of each member's
*shared* income sources of that basis (members with none get 0 and a note). `PERCENT` values must total 100; `FIXED`
values are the amounts. Cents are allocated by the largest-remainder method so shares always add up to the total.
The response lists each member's `amount`, `percent` (formatted, e.g. `"60%"`), `explanation`, plus `steps` and `notes`.

### Budgets
`GET /budgets?month=YYYY-MM` (default this month), `POST /budgets`, `PUT /budgets/{id}`, `DELETE /budgets/{id}` (archives).
Body `{ scope?: PERSONAL|HOUSEHOLD, categoryId?, amount, warnAtPercent? (default 80) }`; no category means all spending.
One active budget per scope and category (`409`). Household budgets may use only default (system) categories and
count members' **shared** spending; personal budgets count all of your own spending. Each budget returns `spent`,
`remaining`, `percentUsed`, `state` (`ON_TRACK` / `NEARING` at `warnAtPercent` / `OVER`) and a calm `summary`
("You've used 92% of this budget. $8.00 left.").

### Savings goals
`GET /savings-goals`, `POST /savings-goals`, `PUT /savings-goals/{id}`, `DELETE /savings-goals/{id}` (archives),
`POST /savings-goals/{id}/contributions` (`{ amount (negative = withdrawal), contributedOn?, note? }`; can't withdraw
more than is saved), `DELETE /savings-contributions/{id}` (only whoever recorded it). Any member can contribute to
a household goal. Goals return `savedAmount`, `remainingAmount`, `percentComplete`, `contributedThisMonth`,
`suggestedMonthly` (to reach the target by its date) and recent contributions.
Recording a contribution doesn't move money; it's a record of what you set aside.

## Implemented — Phase 4 (bank connectivity)

Optional, and off unless the server sets `POCKETWISE_BANK_PROVIDER` (see
[BANK_CONNECTIVITY.md](../development/BANK_CONNECTIVITY.md)). Provider access tokens are never returned.
Another user's connection id → **404**.

| Method & path | Notes |
| --- | --- |
| `GET /bank/status` | `{available, provider, providerLabel, mock, emailVerified, connectionCount, maxConnections}` |
| `POST /bank/link-token` | Body `{connectionId?}` (with an id: the provider's update mode, to repair a connection). Needs a verified email (422 otherwise); max 10 connections |
| `POST /bank/connections` | Body `{publicToken, consent: true}` (400 without consent). Exchanges the token server-side, records `BANK_DATA_ACCESS` consent, imports accounts and transactions. 409 if that bank login is already connected. 201 → connection |
| `GET /bank/connections` | Live connections: `{id, institutionName, provider, mock, status, lastSyncedAt, connectedAt, message, accounts[]}` |
| `POST /bank/connections/{id}/sync` | `{added, updated, removed, matched, connection}`. 429 within a minute of the last attempt |
| `POST /bank/connections/{id}/reconnect` | Call after the provider's update-mode sign-in; sets ACTIVE and syncs |
| `DELETE /bank/connections/{id}?deleteImported=false` | Revokes at the provider, forgets the token. Accounts become manual (keeping the last bank balance); with `deleteImported=true`, bank-imported transactions are deleted and the accounts archived. 204 |
| `POST /bank/connections/{id}/mock/{new-activity\|require-login}` | Development mock bank only; 404 with a real provider |
| `POST /webhooks/{provider}` | Public. Signature-verified (401 if not), idempotent by body hash, 404 for a provider that isn't configured |

Changes to existing resources: accounts gain `connectionId` and `availableBalance` (linked balances can't be set by
hand: 422; their balance is the bank's as of `balanceStatedAt`); transactions gain `fromBank` and `bankMatched`
(bank transactions keep their amount, direction, date, account and pending status: 422 on change); the provider
`PROVIDER_UNAVAILABLE` error is 502.

## Implemented — Phase 5 (reminders and notifications)

| Method | Path | Notes |
| --- | --- | --- |
| GET | `/notifications?unreadOnly=&page=&size=` | Newest first, size ≤ 50; includes `unreadCount` |
| GET | `/notifications/unread-count` | `{ unreadCount }` |
| POST | `/notifications/{id}/read` | 204; 404 for someone else's |
| POST | `/notifications/read-all` | 204 |
| GET | `/notification-preferences` | Lead days, quiet hours, per-type channel switches and which channels are available (server configured, email confirmed, devices/browsers registered) |
| PUT | `/notification-preferences` | `billLeadDays` 0–14, `quietStart`/`quietEnd` both or neither, `preferences[]` (unlisted types keep their setting) |
| POST | `/push-subscriptions` | `{ kind: FCM, token, platform: IOS/ANDROID }` or `{ kind: WEB_PUSH, token: endpoint, p256dh, auth, platform: WEB }`; endpoints must be a known browser push service; idempotent; re-registering moves the token to the caller |
| DELETE | `/push-subscriptions` | `{ kind, token }` |
| GET | `/notifications/web-push-key` | VAPID public key; 404 when browser push isn't configured |

## Implemented — Phase 6 (reports)

| Method | Path | Notes |
| --- | --- | --- |
| GET | `/reports?month=YYYY-MM&months=1..24` | Monthly income/spending (partial month flagged), category breakdown with percent, top-5 category trends, personal vs shared. One currency (the user's default); `otherCurrenciesExcluded` says when other currencies were left out. Future months → 400 |

## Implemented — Phase 7 (sign-in and data rights)

| Method | Path | Notes |
| --- | --- | --- |
| GET | `/auth/providers` | Public. `{google:{enabled, clientId}, apple:{enabled, clientId}}` from `GOOGLE_CLIENT_IDS` / `APPLE_CLIENT_IDS` |
| POST | `/auth/social/{google\|apple}` | Public, rate-limited. `{idToken, nonce, acceptTerms?, displayName?, timezone?, currency?}` → same response as login. 401 for any token that fails verification; 400 when the provider email isn't confirmed or terms are needed for a new account |
| GET | `/users/me/export` | JSON attachment (`pocketwise-export-v1`) of everything held about the caller; `Cache-Control: no-store`; audited |

`User` responses now include `hasPassword` (false for Google/Apple-only accounts).

## Implemented — Phase 8 (money tools)

| Method | Path | Notes |
| --- | --- | --- |
| GET | `/category-rules` | The caller's rules, longest text first |
| POST | `/category-rules` | `{matchText, categoryId, applyToExisting?}` → 201. Text 2–100 chars, stored lowercase; at most 200 rules; duplicate text → 409. Spending categories apply to money out, income categories to money in. `applyToExisting` fills in matching uncategorized transactions (`appliedCount`) |
| PUT / DELETE | `/category-rules/{id}` | Update; delete → 204 (categorized transactions keep their category) |
| POST | `/imports/preview?accountId=` | Multipart: `file` (CSV, OFX or QFX, ≤ 2 MB, ≤ 5,000 lines), optional `layout` JSON part to override the detected CSV columns. **Saves nothing.** Rows come back as NEW, ALREADY_IMPORTED (same fingerprint imported before), POSSIBLE_DUPLICATE (same amount and direction within 3 days on that account, or among the caller's transactions with no account) or ERROR, with a category suggested by the rules. Bank-connected accounts → 422; an OFX in another currency → 422 |
| POST | `/imports` | `{accountId, fileName, format, rows[{date, description, amount, direction, categoryId?, fingerprint}]}` → 201 with imported and skipped counts. Rows whose fingerprint is already on the account are skipped (unique index), so retrying is safe |
| GET | `/imports` | The 20 latest imports |
| DELETE | `/imports/{id}` | Undo: soft-deletes that import's transactions; a second undo → 422 |
| GET | `/recurring-suggestions` | Repeating charges in the last ~13 months (weekly, every 2 weeks, monthly, quarterly, yearly) that aren't bills yet: name, typical amount, whether it varies, next likely date, monthly cost |
| POST / DELETE | `/recurring-suggestions/dismissals` | `{merchantKey}`: “Not a bill”, and undo. 204 |
| GET | `/forecast?days=7..180&everyday=true` | Day-by-day projected balance of the accounts counted in available to spend: unpaid bills you pay (overdue ones today), expected pay, planned savings, likely bills, and optional everyday spending (90-day average, bill payments and repeating charges left out; null with < 14 days of history). Lowest point overall and before the next payday, and the first day below $0. `available:false` without such an account |
| POST | `/forecast/afford` | `{amount, date?, description?, includeEveryday?}` → COMFORTABLE (stays above a cushion of a week of everyday spending, at least $100), TIGHT, ONLY_BY_PAUSING_SAVINGS or SHORT (with shortfall and date), the effect on available to spend when it's before payday, and a later payday that would make it comfortable |
| GET | `/household/settle-up` | Members' paid / share / net for shared spending in the household currency, suggested payments (fewest to settle), the 20 latest recorded payments. Each shared purchase is split equally between members who were in the household on its date or when it was entered; refunds reverse the same way |
| POST | `/household/settlements` | `{fromUserId, toUserId, amount, settledOn?, note?}` → 201. Both must be (current or former) members, one of them the caller; not in the future. Pocketwise records it; it moves no money. Audited |
| DELETE | `/household/settlements/{id}` | By either person or whoever recorded it → 204. Audited |

## Planned endpoints

| Area | Endpoints |
| --- | --- |
| Transactions | `source`, `status` filters |
| Calendar | `scope=` parameter, `GET /calendar/upcoming?limit=` |
