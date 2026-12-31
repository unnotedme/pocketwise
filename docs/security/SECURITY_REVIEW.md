# Security review (phase 7)

_Internal engineering review, 2026-12-20, branch `feature/phase-7-beta`._ This is a structured self-review of the code
and configuration, **not a penetration test or an independent audit**. Both are required before a public launch.

## Scope
API (Spring Boot), web (Next.js), mobile (Expo), shared packages, infrastructure code, and dependencies.

## Controls in place (verified in code and tests)
| Area | Control | Evidence |
| --- | --- | --- |
| Passwords | Delegating encoder (bcrypt), ≥10 characters, equal-time path for unknown emails | `SecurityConfig`, `AuthService.login` |
| Sessions | 15-min access JWT (HS256); 30-day refresh tokens stored hashed, rotated with reuse detection (whole family revoked). A token rotated less than 30 s ago returns its existing replacement; never after logout, password change or family revocation | `SessionService`, `RefreshRotationIntegrationTest` |
| Web tokens | Access token in memory only; refresh token in an HttpOnly, SameSite=Lax, path-scoped cookie plus a custom-header CSRF guard | `RefreshCookies`, api-client |
| Brute force | Per-IP and per-email limits on `/api/v1/auth/*`; failed logins audited | `AuthRateLimitFilter`, `RateLimiter` |
| Google / Apple sign-in | RS256 signature against the provider's keys, issuer, audience, expiry, nonce; link by provider subject; a never-confirmed account loses its password and sessions when an identity is linked (pre-hijacking) | `IdTokenVerifier`, `SocialSignInIntegrationTest` (7 tests) |
| Authorization | Every query is scoped to the caller or their household server-side; other members' private records are never returned | household and budgeting integration tests |
| Bank tokens | AWS KMS (required for real banks) or AES-256-GCM with key ids, never returned to clients or logged; provider calls server-side only | `BANK_CONNECTIVITY.md`, bank tests |
| Logging | No passwords, tokens, account numbers or statement text; IPs stored only as salted hashes; RDS `log_statement=none` | `AuditService`, Terraform |
| Browser | CSP (third parties limited to Google, Apple, Plaid), HSTS in production, `X-Frame-Options: DENY`, `nosniff`, `Referrer-Policy` that sends other sites only our origin (`no-referrer` on pages whose links carry a token), restrictive Permissions-Policy | `apps/web/next.config.ts`; Playwright suite passes with CSP on |
| Push | Web Push only to allow-listed push services (no SSRF via endpoint URLs) | `PushEndpoints`, tests |
| Infrastructure | Only the load balancer is public; API and database in private subnets; TLS 1.2+/1.3; WAF managed rules + per-IP rate limit; KMS encryption at rest; secrets in Secrets Manager, never in code or state | `infrastructure/terraform` |
| Data rights | Account deletion erases financial data and sign-in links; JSON export of your own data | `FinancialDataEraser`, `DataExportIntegrationTest` |

## Findings and follow-ups
| # | Severity | Finding | Status |
| --- | --- | --- | --- |
| 1 | High (prod) | Bank token encryption keys came from environment secrets. | **Built, not yet run against real AWS.** Plaid production refuses to start without `POCKETWISE_BANK_CIPHER=kms`; bank linking stays off in Terraform until `plaid_client_id` is set. Verify encrypt and decrypt on staging before closing. |
| 2 | Medium | Auth rate limiter is in-process: limits are per instance. | **Open.** Terraform pins the API to 1 instance; move limits to Postgres or Redis before scaling out. |
| 3 | Medium | CSP allows `'unsafe-inline'` scripts (Next.js inline bootstrap without nonces). | **Open.** Move to per-request nonces via middleware. |
| 4 | Medium | No multi-factor authentication. | **Open.** Recommend TOTP or passkeys before general availability. |
| 5 | Low | Access JWTs use a single symmetric secret with no rotation procedure. | **Open.** Document rotation (dual-key validation window). |
| 6 | Low | 8 moderate npm advisories (`glob`, `minimatch`), all in mobile build/test tooling (`@expo/fingerprint`, Jest), none in code that runs in the API, web server or the app. | **Accepted for now**; Dependabot added to keep them moving. Java dependencies have not been scanned (OWASP Dependency-Check not run). |
| 7 | Info | `AuditService.record(action, user, ip)` joins the caller's transaction while the long form writes in its own; new-user events must use the short form. | Documented in `SocialSignInService`. |
| 8 | Info | Sentry/monitoring PII scrubbing is not configured because Sentry isn't wired up yet. | Configure `beforeSend` scrubbing when added. |

## Not done (required before public launch)
- Independent penetration test and code audit.
- Threat model workshop with someone outside the build team.
- Terraform validated and applied to a staging account (not done: Terraform isn't installed in this environment).
- Incident response runbook and on-call.
