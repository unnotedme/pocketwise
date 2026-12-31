# System Architecture

## 1. Overview

Pocketwise is a **modular monolith**: one Spring Boot API, one PostgreSQL database, and two
clients (Next.js web, Expo mobile) that share TypeScript packages for types, validation,
design tokens and the API client.

```
┌──────────────┐   ┌────────────────┐
│  Next.js web │   │ Expo mobile    │
│ (apps/web)   │   │ (apps/mobile)  │
└──────┬───────┘   └───────┬────────┘
       │ same-origin /api/v1 (Next rewrite)   │ HTTPS /api/v1 + Bearer
       ▼                                      ▼
┌─────────────────────────────────────────────────┐
│            Spring Boot API (apps/api)           │
│  security · user · household · transaction ·    │
│  income · bill · budget · bank · notification · │
│  calendar · report · audit · webhook            │
└──────┬──────────────┬──────────────┬────────────┘
       ▼              ▼              ▼
  PostgreSQL     Email (SMTP/     Bank provider
  (Flyway)       Resend adapter)  (Plaid / mock adapter)
```

No microservices: domain modules live in one deployable with clear package boundaries.
Cross-module calls go through service interfaces, never through another module's repository.

## 2. Backend layering

```
controller  → HTTP only: parse/validate DTOs, call one service method, map response
service     → business rules, transactions (@Transactional), authorization checks
repository  → Spring Data JPA, data access only
entity      → JPA entities, never serialized to clients
dto         → request/response records with Bean Validation
```

Cross-cutting packages: `config`, `security`, `common` (errors, money, time, pagination),
`audit`.

### Error format
All errors return RFC 9457 `application/problem+json` with stable extra fields:

```json
{ "type": "about:blank", "title": "Validation failed", "status": 400,
  "code": "VALIDATION_ERROR", "detail": "...", "instance": "/api/v1/auth/register",
  "errors": [{ "field": "email", "message": "must be a well-formed email address" }] }
```

## 3. Authentication & sessions

- Passwords hashed with BCrypt (cost 12) behind Spring's `DelegatingPasswordEncoder`.
- **Access token:** HS256 JWT, 15 min, signed with `POCKETWISE_JWT_SECRET`
  (≥ 32 bytes; managed secret in prod). Verified by Spring Security's resource server.
- **Refresh token:** 256-bit random opaque token, SHA-256 hashed in `refresh_tokens`,
  30-day lifetime, **rotated on every use**. Reuse of a revoked token revokes the whole
  token family (theft detection).
- **Rotation grace window:** for 30 s (`POCKETWISE_REFRESH_ROTATION_GRACE`) after a token is rotated, presenting it
  again returns the replacement that was already issued. This covers a page reloaded before the response arrived and
  two tabs refreshing together. The replacement is an HMAC of the old token under a server key, so it can be handed
  out again without storing it and a family never has two live tokens. Tokens revoked by logout, a password change or
  family revocation get no grace.
- **Web:** refresh token lives only in an `HttpOnly; Secure; SameSite=Lax` cookie scoped to
  `/api/v1/auth`. The access token is kept in memory. Because Next.js rewrites `/api/v1/*`
  to the API, the browser sees a single origin (no third-party cookies, no wide CORS).
- **Mobile:** sends `X-Client-Type: mobile`; receives the refresh token in the body and
  stores it in `expo-secure-store` (Keychain / Keystore).
- Email-verification and password-reset tokens: random, hashed at rest, single-use, expiring
  (24 h / 1 h). Password reset revokes all refresh tokens.
- Rate limiting on auth endpoints (per IP + per email) via an in-process token bucket;
  replace with a shared store (Redis) when running more than one API instance.

## 4. Authorization model

- Every resource has an explicit owner (`owner_user_id`) and optional `household_id`.
- `PRIVATE` rows are visible only to their owner — **membership never widens access**.
- `SHARED` rows are visible to active members of the associated household.
- Checks happen in services via an `AccessPolicy` component and are reinforced by repository
  queries that always filter by the current principal (defense in depth). Frontend checks
  are UX only.

## 5. Time and money

- Timestamps: `TIMESTAMPTZ`, stored UTC. Calendar dates (due dates, paydays, transaction
  dates) are `DATE` interpreted in the owner's timezone.
- Scheduled jobs evaluate "today" per user timezone (`ZoneId` from user preferences).
- Money: `NUMERIC(19,2)` + ISO-4217 `CHAR(3)` currency; Java `BigDecimal` with
  `RoundingMode.HALF_EVEN`; TypeScript handles amounts as strings / integer cents
  (`@pocketwise/types` money helpers). Floats are never used for money.

## 6. External providers (ports & adapters)

| Port | Dev adapter | Prod adapter |
| --- | --- | --- |
| `EmailSender` | SMTP → Mailpit (docker compose) | Resend (HTTP) or SMTP |
| `BankDataProvider` | `MockBankDataProvider` (labelled "Development mock") | Plaid |
| `PushSender` | Logging adapter (no tokens logged) | FCM, Web Push (VAPID) |
| `TokenCipher` | AES-256-GCM with local key | AES-GCM with KMS-managed data key |

Adapters are selected by configuration (`pocketwise.email.provider`, etc.). Missing
credentials in prod fail fast at startup instead of silently falling back to mocks.

## 7. Background processing

Spring `@Scheduled` jobs (single instance in v1, guarded by a Postgres advisory lock so
scaling out does not double-send). Notifications are persisted first (`notifications` with
a unique idempotency key), then dispatched with retry/backoff and delivery status.

## 8. Clients

- **Web:** Next.js App Router, Tailwind CSS v4 with tokens from `@pocketwise/design-tokens`,
  shadcn/ui-style components (Radix primitives + CVA), TanStack Query, React Hook Form + Zod.
- **Mobile:** Expo Router, React Native `StyleSheet` themed from the same tokens (see
  TECH_STACK for why not NativeWind yet), TanStack Query, React Hook Form + Zod,
  `expo-secure-store`.
- Shared: `@pocketwise/types`, `@pocketwise/validation`, `@pocketwise/api-client`,
  `@pocketwise/design-tokens` — platform-agnostic TypeScript only; no UI components shared.

## 9. Observability

- Structured logs with request IDs; a log scrubber pattern-masks tokens/emails.
- Spring Actuator health/readiness probes.
- Sentry (or equivalent) planned via `SENTRY_DSN`, disabled when unset.

## 10. Deployment (target)

Containers built from `infrastructure/docker` Dockerfiles; managed PostgreSQL with
encryption at rest and PITR; TLS terminated at the load balancer; secrets from a managed
secret store. Canadian data residency (e.g. `ca-central-1`) preferred for PIPEDA alignment.
