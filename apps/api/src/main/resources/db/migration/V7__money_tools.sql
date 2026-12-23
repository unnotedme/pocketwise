-- Phase 8: category rules, statement file import, recurring-charge suggestions and household settle-up.

-- ---------------------------------------------------------------------------------------------
-- Category rules: "descriptions containing <match_text> go in <category>". Applied to new manual,
-- imported and bank transactions that have no category yet. Expense categories apply to money out,
-- income categories to money in. When several rules match, the longest match_text wins.
-- ---------------------------------------------------------------------------------------------
CREATE TABLE category_rules (
    id             UUID         PRIMARY KEY,
    owner_user_id  UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    match_text     VARCHAR(100) NOT NULL,
    category_id    UUID         NOT NULL REFERENCES categories (id) ON DELETE CASCADE,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT category_rules_match_lower CHECK (match_text = lower(match_text)),
    CONSTRAINT category_rules_match_not_blank CHECK (length(btrim(match_text)) >= 2)
);
CREATE UNIQUE INDEX category_rules_owner_match_uq ON category_rules (owner_user_id, match_text);

-- ---------------------------------------------------------------------------------------------
-- Statement file imports (CSV / OFX / QFX downloaded from the bank's website). Only the parsed
-- transactions are kept; the file itself and any account numbers in it are never stored.
-- ---------------------------------------------------------------------------------------------
CREATE TABLE transaction_imports (
    id              UUID         PRIMARY KEY,
    owner_user_id   UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    account_id      UUID         NOT NULL REFERENCES financial_accounts (id) ON DELETE CASCADE,
    file_name       VARCHAR(200) NOT NULL,
    format          VARCHAR(5)   NOT NULL,
    imported_count  INTEGER      NOT NULL,
    skipped_count   INTEGER      NOT NULL,
    undone_at       TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT transaction_imports_format CHECK (format IN ('CSV', 'OFX'))
);
CREATE INDEX transaction_imports_owner_idx ON transaction_imports (owner_user_id, created_at DESC);

ALTER TABLE transactions
    ADD COLUMN import_id          UUID REFERENCES transaction_imports (id) ON DELETE SET NULL,
    ADD COLUMN import_fingerprint VARCHAR(80);
ALTER TABLE transactions DROP CONSTRAINT transactions_source;
ALTER TABLE transactions ADD CONSTRAINT transactions_source
    CHECK (source IN ('MANUAL', 'BANK_IMPORT', 'RECURRING', 'ADJUSTMENT', 'FILE_IMPORT'));
-- Importing the same statement twice can't create the same transaction twice.
CREATE UNIQUE INDEX transactions_import_fingerprint_uq ON transactions (account_id, import_fingerprint)
    WHERE deleted_at IS NULL AND import_fingerprint IS NOT NULL;
CREATE INDEX transactions_import_idx ON transactions (import_id) WHERE import_id IS NOT NULL;

-- ---------------------------------------------------------------------------------------------
-- Recurring-charge suggestions the user said are not bills ("Not a bill"), keyed by merchant.
-- ---------------------------------------------------------------------------------------------
CREATE TABLE recurring_dismissals (
    owner_user_id  UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    merchant_key   VARCHAR(100) NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (owner_user_id, merchant_key)
);

-- ---------------------------------------------------------------------------------------------
-- Household settle-up. Shared spending is split equally between the members who were in the
-- household on the day of each purchase; a settlement records one member paying another back.
-- ---------------------------------------------------------------------------------------------
CREATE TABLE household_settlements (
    id                   UUID          PRIMARY KEY,
    household_id         UUID          NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    from_user_id         UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    to_user_id           UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    amount               NUMERIC(19,2) NOT NULL,
    currency             VARCHAR(3)    NOT NULL,
    settled_on           DATE          NOT NULL,
    note                 VARCHAR(200),
    recorded_by_user_id  UUID          REFERENCES users (id) ON DELETE SET NULL,
    deleted_at           TIMESTAMPTZ,
    created_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT household_settlements_amount_positive CHECK (amount > 0),
    CONSTRAINT household_settlements_currency_iso CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT household_settlements_two_people CHECK (from_user_id <> to_user_id)
);
CREATE INDEX household_settlements_household_idx ON household_settlements (household_id, settled_on DESC)
    WHERE deleted_at IS NULL;
