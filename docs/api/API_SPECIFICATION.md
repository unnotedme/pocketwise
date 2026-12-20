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
| POST | `/auth/refresh` | `{refreshToken?}` (mobile) or cookie (web) | 200 `AuthResponse` |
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
| DELETE | `/users/me` | `{password}` — deletes account (see DATABASE_DESIGN retention) |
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
− planned savings (0 until phase 3). `billsThrough` is the day before the next expected payday, else month end.
Expected income is never added. `amount` is `null` when no account counts toward it.

## Planned endpoints

| Area | Endpoints |
| --- | --- |
| Dashboard | `?scope=personal|household` (phase 3) |
| Transactions | `ownership`, `source`, `status` filters (phase 3/4) |
| Households | `POST /households`, `GET/PATCH /households/{id}`, `DELETE /households/{id}/members/{userId}`, `POST /households/{id}/leave`, `GET/PUT /households/{id}/contribution-rule`, `GET /households/{id}/contributions?month=` |
| Invitations | `POST /households/{id}/invitations`, `GET /invitations/mine`, `POST /invitations/{token}/accept|decline`, `DELETE /households/{id}/invitations/{invId}` |
| Budgets | `GET/POST /budgets`, `GET/PATCH/DELETE /budgets/{id}`, `GET /budgets/{id}/progress` |
| Savings goals | `GET/POST /savings-goals`, `PATCH/DELETE /savings-goals/{id}` |
| Calendar | `scope=` parameter, `GET /calendar/upcoming?limit=` |
| Notifications | `GET /notifications`, `POST /notifications/{id}/read`, `GET/PUT /notification-preferences`, `POST /push-tokens` |
| Bank | `POST /bank/link-token`, `POST /bank/connections` (public token exchange), `GET /bank/connections`, `POST /bank/connections/{id}/sync`, `POST /bank/connections/{id}/reconnect`, `DELETE /bank/connections/{id}` |
| Webhooks | `POST /webhooks/{provider}` (public, signature-verified, idempotent) |
| Reports | `GET /reports/income-vs-expenses`, `/reports/categories`, `/reports/trends`, `/reports/ownership` |
