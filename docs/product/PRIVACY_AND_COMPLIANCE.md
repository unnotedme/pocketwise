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
| Consent | Explicit acceptance at sign-up; separate, revocable consents for marketing email and bank-data access (phase 4). |
| Limiting collection | Email, display name and preferences; in phase 2, manually entered accounts, transactions, income and bills. Account numbers are never collected (only an optional last-4 "mask", enforced by a DB CHECK). No SIN, DOB or address. Bank connections are optional. |
| Limiting use, disclosure, retention | Account deletion anonymizes PII and hard-deletes all of the user's financial records in the same transaction (no grace period). Audit IPs are salted hashes. Soft-deleted transactions/bills of active accounts are retained until account deletion; a purge policy for those is still to be decided. |
| Accuracy | Users can edit their profile at any time. |
| Safeguards | BCrypt passwords; hashed single-use tokens; rotating refresh tokens with reuse detection; HttpOnly cookies; TLS; encryption at rest (managed DB); KMS-encrypted provider tokens (phase 4); rate limiting; no secrets or PII in logs. |
| Openness | Public Privacy Policy (draft placeholder today). |
| Individual access | Data export endpoint planned (phase 7). |
| Challenging compliance | Contact channel + privacy officer before beta. |

## Household-specific privacy
- Joining a household never exposes `PRIVATE` records. Server-side checks + repository filters, covered by
  automated tests (phase 3).
- Combined income is shown only when each member explicitly shares it.

## Data residency
Host in Canadian regions. Sub-processors (email, error monitoring, bank aggregator) must be listed, with
cross-border transfers disclosed.

## Open items before beta
- [ ] Privacy counsel review; finalize Terms and Privacy Policy
- [ ] Privacy impact assessment (required for Quebec users)
- [ ] Breach response runbook and notification process (OPC + affected individuals)
- [ ] Data export (access requests)
- [ ] Sub-processor list and data processing agreements
