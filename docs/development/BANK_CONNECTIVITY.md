# Bank connectivity (Phase 4)

Connecting a bank is **optional**. Everything in Pocketwise works with accounts tracked by hand, and bank linking is
**off by default** (`POCKETWISE_BANK_PROVIDER=none`).

## Providers

| `POCKETWISE_BANK_PROVIDER` | What it is | Where it may run |
| --- | --- | --- |
| `none` (default) | Bank linking off. The UI hides "Connect a bank". | Anywhere |
| `mock` | **Development mock bank.** Fake, deterministic data ("Development Mock Bank": Mock Chequing, Mock Visa, about six weeks of history, two pending items). Labelled "Test data" everywhere in the UI. Dev-only controls simulate new activity and "sign in again". | Default in the `dev` profile and in tests. **Startup fails under the `prod` profile.** |
| `plaid` | Plaid via Plaid Link (`/link/token/create`, `/item/public_token/exchange`, `/transactions/sync`, `/item/remove`). | Sandbox: any environment with sandbox keys. **Production: refused at startup** until managed keys exist (see below). |

The provider sits behind `BankDataProvider` (`apps/api/.../bank/provider`). Adding another aggregator means one
new adapter; nothing else changes.

## Running with the mock bank (local development)

Nothing to configure: the `dev` profile selects `mock` with a dev-only token key. Start the API and web as usual, sign
up, confirm your email (Mailpit at http://localhost:8025), then go to **Accounts → Connect a bank**.

## Running with Plaid sandbox

1. Create a free Plaid developer account and copy the **sandbox** client id and secret.
2. Generate a token-encryption key: `openssl rand -base64 32`.
3. Set, in your shell or a local `.env` that is never committed:
   ```
   POCKETWISE_BANK_PROVIDER=plaid
   PLAID_CLIENT_ID=...
   PLAID_SECRET=...            # sandbox secret
   PLAID_ENV=sandbox
   POCKETWISE_BANK_TOKEN_KEY=... # the base64 key from step 2
   ```
4. In Plaid Link, use Plaid's documented sandbox test credentials (the institution's test username/password shown
   in Plaid's docs). These go to Plaid's own window, never to Pocketwise.
5. Webhooks are optional in sandbox (manual "Sync now" and the 6-hourly scheduled sync still work). To receive them,
   expose the API over HTTPS (e.g. a tunnel) and set `PLAID_WEBHOOK_URL=https://<host>/api/v1/webhooks/plaid`.

**Not verified against the real Plaid sandbox in this repository.** The adapter is tested against recorded-shape
responses (`PlaidBankDataProviderTest`) and the webhook signature check against generated ES256 keys; no Plaid
credentials were available during development. Do a sandbox run before relying on it.

## Security model

- **No bank credentials, ever.** Users sign in inside the provider's window; we receive a one-time public token and
  exchange it server-side.
- **Access tokens** are encrypted with AES-256-GCM, bound to the connection id (as associated data), stored with a key
  id so keys can rotate (`pocketwise.bank.token-keys` map + `active-key-id`; keep old keys until no row uses them).
  They are never returned by any endpoint and never logged; `toString()` of every holder hides them.
- **Production** requires `POCKETWISE_BANK_CIPHER=kms` (envelope encryption with a managed key). That cipher is not
  implemented yet, so a production Plaid configuration **fails at startup** on purpose.
- Connecting requires a **verified email** and **explicit consent** each time (stored in `user_consents` as
  `BANK_DATA_ACCESS`, version `2026-12`); disconnecting the last connection records the consent as withdrawn.
- **Webhooks** are public but verified: the `Plaid-Verification` ES256 JWS must be signed by a Plaid key
  (fetched and cached by key id), be at most 5 minutes old, and carry the SHA-256 of the exact body. Deliveries are
  idempotent (`webhook_events` unique on provider + body hash). Syncs triggered by webhooks run in the background.
- Imported transactions are **private by default**, like everything else.

## How sync works

- One sync per connection at a time (`pg_try_advisory_xact_lock`); manual "Sync now" has a 1-minute cooldown.
- All pages are fetched first; the cursor is saved only after the changes are applied. A mid-pagination change at the
  provider restarts from the saved cursor (up to 3 times).
- **Pending → posted** updates the same row, keeping the category, description, notes and sharing the user chose.
- A new bank transaction that matches **exactly one** transaction the user entered on that account (same direction
  and amount, dated 4 days before to 2 days after) is merged into it ("Confirmed by bank") instead of duplicated.
- A transaction the user deleted is **never imported again** (the unique key includes deleted rows).
- Linked balances are **the bank's figure**, restated every sync; imported transactions don't adjust them again.
  Manual entries on a linked account from the last 7 days that the bank hasn't confirmed yet still count.
- Errors map to calm states: `NEEDS_REAUTH` ("needs you to sign in again" → Reconnect), `ERROR` (sync paused, retried
  by the scheduler).

## Not done yet (known limitations)

- `kms` cipher and Plaid production (blocked on production infrastructure, phase 7).
- Connecting and reconnecting from the **mobile app** (needs Plaid's native SDK); mobile shows status and Sync now.
- Plaid OAuth institutions need `PLAID_REDIRECT_URI` and a redirect page; the web app has no OAuth return page yet.
- Imported transactions stay locked (amount, date, account) even after the bank is disconnected.
- Matching bank transactions to **bills and income occurrences** (marking a bill paid automatically) is not built.
