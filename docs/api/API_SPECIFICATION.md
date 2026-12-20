# API Specification

Base URL: `/api/v1` · JSON · Auth: `Authorization: Bearer <accessToken>` unless marked public.
Live OpenAPI: `http://localhost:8080/swagger-ui.html` (dev profile).

## Conventions

- **Errors:** RFC 9457 problem details with `code` and optional `errors[]` (see SYSTEM_ARCHITECTURE §2).
- **Pagination:** `?page=0&size=25&sort=transactionDate,desc` → `{ items, page, size, totalItems, totalPages }`. Max `size` 100.
- **Money:** `{ "amount": "12.34", "currency": "CAD" }` — amount is a decimal **string**.
- **Dates:** `YYYY-MM-DD` for calendar dates, ISO-8601 UTC for instants.
- **Idempotency:** `POST` endpoints that create financial records accept `Idempotency-Key`.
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

## Planned endpoints

| Area | Endpoints |
| --- | --- |
| Dashboard | `GET /dashboard?scope=personal|household` |
| Transactions | `GET/POST /transactions`, `GET/PATCH/DELETE /transactions/{id}`, filters: `from,to,categoryId,accountId,ownership,source,status,q` |
| Categories | `GET/POST /categories`, `PATCH/DELETE /categories/{id}` |
| Accounts | `GET/POST /accounts`, `PATCH/DELETE /accounts/{id}` |
| Income | `GET/POST /income-sources`, `PATCH/DELETE /income-sources/{id}`, `GET /income-occurrences`, `POST /income-occurrences/{id}/confirm` |
| Bills | `GET/POST /bills`, `PATCH/DELETE /bills/{id}`, `GET /bill-occurrences`, `POST /bill-occurrences/{id}/pay|skip` |
| Households | `POST /households`, `GET/PATCH /households/{id}`, `DELETE /households/{id}/members/{userId}`, `POST /households/{id}/leave`, `GET/PUT /households/{id}/contribution-rule`, `GET /households/{id}/contributions?month=` |
| Invitations | `POST /households/{id}/invitations`, `GET /invitations/mine`, `POST /invitations/{token}/accept|decline`, `DELETE /households/{id}/invitations/{invId}` |
| Budgets | `GET/POST /budgets`, `GET/PATCH/DELETE /budgets/{id}`, `GET /budgets/{id}/progress` |
| Savings goals | `GET/POST /savings-goals`, `PATCH/DELETE /savings-goals/{id}` |
| Calendar | `GET /calendar?from=&to=&scope=`, `GET /calendar/upcoming?limit=` |
| Notifications | `GET /notifications`, `POST /notifications/{id}/read`, `GET/PUT /notification-preferences`, `POST /push-tokens` |
| Bank | `POST /bank/link-token`, `POST /bank/connections` (public token exchange), `GET /bank/connections`, `POST /bank/connections/{id}/sync`, `POST /bank/connections/{id}/reconnect`, `DELETE /bank/connections/{id}` |
| Webhooks | `POST /webhooks/{provider}` (public, signature-verified, idempotent) |
| Reports | `GET /reports/income-vs-expenses`, `/reports/categories`, `/reports/trends`, `/reports/ownership` |
