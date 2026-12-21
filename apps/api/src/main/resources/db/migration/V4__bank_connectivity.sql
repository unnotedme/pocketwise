-- Phase 4: bank connectivity through an aggregator (Plaid, or a clearly labelled development mock).
-- Bank credentials are never stored: the user signs in to their bank inside the provider's own UI and we
-- receive an access token, which is stored only encrypted (AES-256-GCM, key id recorded for rotation).

CREATE TABLE financial_connections (
    id                       UUID         PRIMARY KEY,
    owner_user_id            UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    provider                 VARCHAR(20)  NOT NULL,
    provider_item_id         VARCHAR(100) NOT NULL,
    institution_name         VARCHAR(120) NOT NULL,
    encrypted_access_token   BYTEA,
    token_key_id             VARCHAR(40),
    status                   VARCHAR(20)  NOT NULL,
    sync_cursor              TEXT,
    last_synced_at           TIMESTAMPTZ,
    last_sync_attempt_at     TIMESTAMPTZ,
    last_error_code          VARCHAR(40),
    revoked_at               TIMESTAMPTZ,
    created_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT connections_provider CHECK (provider IN ('MOCK', 'PLAID')),
    CONSTRAINT connections_status CHECK (status IN ('ACTIVE', 'NEEDS_REAUTH', 'ERROR', 'REVOKED')),
    -- A live connection always has a token; a revoked one never keeps it.
    CONSTRAINT connections_token_shape CHECK (
        (status = 'REVOKED' AND encrypted_access_token IS NULL)
        OR (status <> 'REVOKED' AND encrypted_access_token IS NOT NULL AND token_key_id IS NOT NULL))
);
CREATE UNIQUE INDEX connections_provider_item_uq ON financial_connections (provider, provider_item_id);
CREATE INDEX connections_owner_idx ON financial_connections (owner_user_id);

ALTER TABLE financial_accounts
    ADD COLUMN connection_id        UUID REFERENCES financial_connections (id) ON DELETE SET NULL,
    ADD COLUMN provider_account_id  VARCHAR(100),
    ADD COLUMN available_balance    NUMERIC(19,2),
    ADD CONSTRAINT accounts_provider_shape CHECK ((connection_id IS NULL) = (provider_account_id IS NULL));
CREATE UNIQUE INDEX accounts_provider_account_uq ON financial_accounts (connection_id, provider_account_id)
    WHERE connection_id IS NOT NULL;

ALTER TABLE transactions
    ADD COLUMN provider_transaction_id  VARCHAR(100),
    ADD COLUMN provider_description     VARCHAR(200),
    ADD COLUMN bank_matched_at          TIMESTAMPTZ;
-- Deduplication: one row per provider transaction per account (soft-deleted rows included, so a
-- transaction the user removed is never re-imported).
CREATE UNIQUE INDEX transactions_provider_uq ON transactions (account_id, provider_transaction_id)
    WHERE provider_transaction_id IS NOT NULL;

-- Webhook idempotency: the same delivery (same body) is processed once.
CREATE TABLE webhook_events (
    id               UUID         PRIMARY KEY,
    provider         VARCHAR(20)  NOT NULL,
    payload_sha256   VARCHAR(64)  NOT NULL,
    event_type       VARCHAR(80)  NOT NULL,
    provider_item_id VARCHAR(100),
    status           VARCHAR(20)  NOT NULL,
    received_at      TIMESTAMPTZ  NOT NULL,
    processed_at     TIMESTAMPTZ,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT webhook_events_status CHECK (status IN ('RECEIVED', 'PROCESSED', 'IGNORED', 'FAILED'))
);
CREATE UNIQUE INDEX webhook_events_payload_uq ON webhook_events (provider, payload_sha256);
