# Privacy & Compliance Considerations (Canada)

> These are engineering notes, **not legal advice**. Pocketwise does not claim compliance with PIPEDA or any
> provincial law until qualified privacy counsel has reviewed the product, policies and data flows.

## Applicable frameworks to review
- **PIPEDA** (federal private-sector privacy law) and its 10 fair information principles.
- **Quebec Law 25** (Act respecting the protection of personal information in the private sector): privacy
  impact assessments, privacy-by-default settings, a designated person in charge, breach notification.
- **Alberta PIPA** and **British Columbia PIPA**: substantially similar provincial private-sector laws.
- Pending federal reform (successor to Bill C-27 / CPPA): monitor.
- Open-banking / consumer-driven banking framework: relevant for phase 4 bank connectivity.

## How the design supports the principles (current + planned)

| Principle | Implementation |
| --- | --- |
| Accountability | Audit log of security-relevant events (`audit_logs`); a privacy officer is needed before beta. |
| Identifying purposes | Consent records (`user_consents`) with version for Terms and Privacy Policy; purposes listed in the Privacy Policy (draft). |
| Consent | Explicit acceptance at sign-up; separate, revocable consents for marketing email and bank-data access. Bank access: explicit consent on every new connection (recorded as `BANK_DATA_ACCESS`, version `2026-12`), recorded as withdrawn when the last connection is disconnected. |
| Limiting collection | Email, display name and preferences; in phase 2, manually entered accounts, transactions, income and bills. Account numbers are never collected (only an optional last-4 "mask", enforced by a DB CHECK). No SIN, DOB or address. Bank connections are optional. |
| Limiting use, disclosure, retention | Account deletion anonymizes PII and hard-deletes all of the user's financial records in the same transaction (no grace period). Audit IPs are salted hashes. Soft-deleted transactions/bills of active accounts are retained until account deletion; a purge policy for those is still to be decided. |
| Accuracy | Users can edit their profile at any time. |
| Safeguards | BCrypt passwords; hashed single-use tokens; rotating refresh tokens with reuse detection; HttpOnly cookies; TLS; encryption at rest (managed DB); provider access tokens encrypted with AES-256-GCM per connection and never sent to clients (a managed KMS key is required before Plaid production, which is refused at startup until then); rate limiting; no secrets or PII in logs. |
| Openness | Public Privacy Policy (draft placeholder today). |
| Individual access | **Built (phase 7):** Settings → Your data → Download my data (JSON of everything held about you, without secrets or other members' records). |
| Challenging compliance | Contact channel + privacy officer before beta. |

## Household-specific privacy
- Joining a household never exposes `PRIVATE` records. Server-side checks + repository filters, covered by
  automated tests (phase 3).
- Combined income is shown only when each member explicitly shares it.

## Bank-connection privacy (phase 4)
- Read-only access; bank credentials go only to the aggregator's window and are never seen or stored by Pocketwise.
- Imported accounts and transactions are private by default; disconnecting revokes access at the provider, deletes
  the token, and lets the user keep or delete what was imported. Account deletion revokes connections first.
- Provider tokens, account numbers and transaction details are not logged; webhook records keep only a body hash.

## Notification privacy (phase 5)
- Reminders contain personal financial details (a bill's name and amount), so they're shown only to their owner,
  erased with the account, and their bodies are never logged.
- Email reminders go only to confirmed addresses and every email links to notification settings; each type and
  channel can be switched off. Email marketing is a separate matter and isn't sent (CASL review still needed before
  any promotional email).
- Push notifications pass through Google (FCM) or the browser vendor's push service; browser payloads are end-to-end
  encrypted (RFC 8291), FCM payloads are not. Lock-screen previews can show amounts: a "hide amounts on the lock
  screen" option is an open item.

## Data residency
Host in Canadian regions. Sub-processors (email such as Resend, push services such as Firebase, error monitoring, bank aggregator) must be listed, with
cross-border transfers disclosed.

## Open items before beta
- [ ] Privacy counsel review; finalize Terms and Privacy Policy
- [ ] Privacy impact assessment (required for Quebec users)
- [ ] Breach response runbook and notification process (OPC + affected individuals)
- [x] Data export (access requests): `GET /api/v1/users/me/export`, Settings → Your data
- [ ] Sub-processor list and data processing agreements (including the bank aggregator)
- [ ] Review the bank-data consent wording and the aggregator's terms with counsel; check the open-banking framework status

## PIPEDA review (phase 7, engineering self-assessment)

_This is an engineering checklist against PIPEDA's 10 fair information principles, prepared 2026-12-20. It is **not
legal advice and not a compliance claim**. A Canadian privacy lawyer must review the product, the privacy policy and
the terms before the beta opens to the public._

| Principle | Where Pocketwise stands | Gap |
| --- | --- | --- |
| 1. Accountability | Privacy decisions documented here and in the security review. | Name a privacy officer and publish their contact. |
| 2. Identifying purposes | Purposes stated at sign-up and in the privacy policy draft. | Lawyer review of the policy text. |
| 3. Consent | Terms/privacy consent recorded with version; separate explicit consent before each bank connection; Google/Apple sign-in states that continuing accepts the terms. | Review whether marketing emails ever happen (they don't today) and wording of the Google/Apple notice. |
| 4. Limiting collection | No bank credentials ever; only last 4 digits of account numbers; optional fields optional. | — |
| 5. Limiting use, disclosure, retention | No selling or sharing of data; household members see only shared items. | Written retention schedule (audit logs, backups: 14 days PITR) and backup deletion after account deletion. |
| 6. Accuracy | Users edit or delete their records; bank data refreshes from the source. | — |
| 7. Safeguards | See `docs/security/SECURITY_REVIEW.md`. | Open findings there (KMS cipher check on staging, MFA, pen test). |
| 8. Openness | Privacy policy page exists. | Publish plain-language summary; lawyer review. |
| 9. Individual access | JSON export (built this phase). | Human process for requests by email. |
| 10. Challenging compliance | — | Complaint process and contact; mention the Office of the Privacy Commissioner. |

Also to review with counsel: Quebec Law 25 (privacy impact assessment for transfers outside Quebec, privacy-by-default),
breach notification under PIPEDA (record-keeping of all breaches), and service providers' locations (Resend, Plaid,
Firebase, Google/Apple sign-in may process data outside Canada).
