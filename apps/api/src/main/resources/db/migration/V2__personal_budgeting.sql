-- Milestone 2: personal budgeting.
-- Categories, manual accounts, transactions, income sources + occurrences, bills + occurrences + payments.
-- Money is NUMERIC(19,2) with an ISO-4217 currency column. Dates in the owner's timezone are DATE.
-- Household columns (household_id, ownership) arrive with Milestone 3.

-- ---------------------------------------------------------------------------------------------
-- Categories: owner_user_id NULL = system default (read-only, shared by everyone).
-- ---------------------------------------------------------------------------------------------
CREATE TABLE categories (
    id             UUID        PRIMARY KEY,
    owner_user_id  UUID        REFERENCES users (id) ON DELETE CASCADE,
    name           VARCHAR(60) NOT NULL,
    kind           VARCHAR(10) NOT NULL,
    icon           VARCHAR(40) NOT NULL,
    color          VARCHAR(7)  NOT NULL,
    sort_order     INT         NOT NULL DEFAULT 1000,
    archived_at    TIMESTAMPTZ,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT categories_kind CHECK (kind IN ('EXPENSE', 'INCOME')),
    CONSTRAINT categories_color_hex CHECK (color ~ '^#[0-9A-F]{6}$'),
    CONSTRAINT categories_name_not_blank CHECK (length(btrim(name)) > 0)
);
CREATE UNIQUE INDEX categories_owner_name_uq ON categories (owner_user_id, kind, lower(name))
    WHERE archived_at IS NULL AND owner_user_id IS NOT NULL;
CREATE UNIQUE INDEX categories_system_name_uq ON categories (kind, lower(name))
    WHERE owner_user_id IS NULL;

-- Fixed ids so clients and later migrations can reference system categories safely.
INSERT INTO categories (id, owner_user_id, name, kind, icon, color, sort_order) VALUES
    ('00000000-0000-4000-8000-000000000101', NULL, 'Housing',             'EXPENSE', 'home',          '#315641', 10),
    ('00000000-0000-4000-8000-000000000102', NULL, 'Utilities',           'EXPENSE', 'plug',          '#5B7F8F', 20),
    ('00000000-0000-4000-8000-000000000103', NULL, 'Groceries',           'EXPENSE', 'shopping-cart', '#48856A', 30),
    ('00000000-0000-4000-8000-000000000104', NULL, 'Dining out',          'EXPENSE', 'utensils',      '#C98267', 40),
    ('00000000-0000-4000-8000-000000000105', NULL, 'Transportation',      'EXPENSE', 'car',           '#6B6FA3', 50),
    ('00000000-0000-4000-8000-000000000106', NULL, 'Phone & internet',    'EXPENSE', 'wifi',          '#4F8A8B', 60),
    ('00000000-0000-4000-8000-000000000107', NULL, 'Insurance',           'EXPENSE', 'shield',        '#7A6A55', 70),
    ('00000000-0000-4000-8000-000000000108', NULL, 'Health',              'EXPENSE', 'heart-pulse',   '#B05F6D', 80),
    ('00000000-0000-4000-8000-000000000109', NULL, 'Subscriptions',       'EXPENSE', 'repeat',        '#8A6FA8', 90),
    ('00000000-0000-4000-8000-000000000110', NULL, 'Shopping',            'EXPENSE', 'shopping-bag',  '#B7834A', 100),
    ('00000000-0000-4000-8000-000000000111', NULL, 'Entertainment',       'EXPENSE', 'clapperboard',  '#A0628F', 110),
    ('00000000-0000-4000-8000-000000000112', NULL, 'Childcare & family',  'EXPENSE', 'baby',          '#D39B50', 120),
    ('00000000-0000-4000-8000-000000000113', NULL, 'Debt payments',       'EXPENSE', 'landmark',      '#5F6B63', 130),
    ('00000000-0000-4000-8000-000000000114', NULL, 'Gifts & donations',   'EXPENSE', 'gift',          '#C66D68', 140),
    ('00000000-0000-4000-8000-000000000115', NULL, 'Other',               'EXPENSE', 'circle-dashed', '#8C958F', 150),
    ('00000000-0000-4000-8000-000000000201', NULL, 'Salary & wages',      'INCOME',  'briefcase',     '#315641', 10),
    ('00000000-0000-4000-8000-000000000202', NULL, 'Self-employment',     'INCOME',  'laptop',        '#48856A', 20),
    ('00000000-0000-4000-8000-000000000203', NULL, 'Government benefits', 'INCOME',  'landmark',      '#5B7F8F', 30),
    ('00000000-0000-4000-8000-000000000204', NULL, 'Refunds',             'INCOME',  'undo-2',        '#B7834A', 40),
    ('00000000-0000-4000-8000-000000000205', NULL, 'Other income',        'INCOME',  'circle-dashed', '#8C958F', 50);

-- ---------------------------------------------------------------------------------------------
-- Manual financial accounts. The user states a balance at a moment (balance_recorded_at, on local
-- date opening_date). Current balance = opening_balance + transactions dated after opening_date,
-- plus transactions dated opening_date that were entered after balance_recorded_at. Computed at read
-- time, never stored, so it cannot drift.
-- ---------------------------------------------------------------------------------------------
CREATE TABLE financial_accounts (
    id                    UUID          PRIMARY KEY,
    owner_user_id         UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name                  VARCHAR(80)   NOT NULL,
    type                  VARCHAR(20)   NOT NULL,
    currency              VARCHAR(3)    NOT NULL,
    institution_name      VARCHAR(80),
    mask                  VARCHAR(4),
    opening_balance       NUMERIC(19,2) NOT NULL DEFAULT 0,
    opening_date          DATE          NOT NULL,
    balance_recorded_at   TIMESTAMPTZ   NOT NULL,
    include_in_available  BOOLEAN       NOT NULL,
    archived_at           TIMESTAMPTZ,
    created_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT accounts_type CHECK (type IN ('CHEQUING', 'SAVINGS', 'CREDIT_CARD', 'LINE_OF_CREDIT', 'CASH', 'INVESTMENT', 'OTHER')),
    CONSTRAINT accounts_currency_iso CHECK (currency ~ '^[A-Z]{3}$'),
    -- Only the last four digits may ever be stored; never a full account number.
    CONSTRAINT accounts_mask_last4 CHECK (mask IS NULL OR mask ~ '^[0-9]{4}$'),
    CONSTRAINT accounts_name_not_blank CHECK (length(btrim(name)) > 0)
);
CREATE INDEX accounts_owner_idx ON financial_accounts (owner_user_id) WHERE archived_at IS NULL;

-- ---------------------------------------------------------------------------------------------
-- Transactions. amount is always positive; direction says which way money moved.
-- TRANSFER moves money from account_id to transfer_account_id and is excluded from spending/income.
-- ---------------------------------------------------------------------------------------------
CREATE TABLE transactions (
    id                   UUID          PRIMARY KEY,
    owner_user_id        UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    account_id           UUID          REFERENCES financial_accounts (id),
    transfer_account_id  UUID          REFERENCES financial_accounts (id),
    category_id          UUID          REFERENCES categories (id),
    description          VARCHAR(200)  NOT NULL,
    amount               NUMERIC(19,2) NOT NULL,
    currency             VARCHAR(3)    NOT NULL,
    direction            VARCHAR(10)   NOT NULL,
    transaction_date     DATE          NOT NULL,
    status               VARCHAR(10)   NOT NULL DEFAULT 'POSTED',
    source               VARCHAR(15)   NOT NULL DEFAULT 'MANUAL',
    payment_method       VARCHAR(20),
    notes                VARCHAR(1000),
    deleted_at           TIMESTAMPTZ,
    created_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT transactions_amount_positive CHECK (amount > 0),
    CONSTRAINT transactions_currency_iso CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT transactions_direction CHECK (direction IN ('DEBIT', 'CREDIT', 'TRANSFER')),
    CONSTRAINT transactions_status CHECK (status IN ('PENDING', 'POSTED')),
    CONSTRAINT transactions_source CHECK (source IN ('MANUAL', 'BANK_IMPORT', 'RECURRING', 'ADJUSTMENT')),
    CONSTRAINT transactions_payment_method CHECK (payment_method IS NULL OR payment_method IN
        ('DEBIT_CARD', 'CREDIT_CARD', 'CASH', 'E_TRANSFER', 'PRE_AUTHORIZED', 'CHEQUE', 'OTHER')),
    CONSTRAINT transactions_transfer_shape CHECK (
        (direction = 'TRANSFER') = (transfer_account_id IS NOT NULL)
        AND (direction <> 'TRANSFER' OR (account_id IS NOT NULL AND account_id <> transfer_account_id AND category_id IS NULL))),
    CONSTRAINT transactions_description_not_blank CHECK (length(btrim(description)) > 0)
);
CREATE INDEX transactions_owner_date_idx ON transactions (owner_user_id, transaction_date DESC, created_at DESC)
    WHERE deleted_at IS NULL;
CREATE INDEX transactions_account_idx ON transactions (account_id) WHERE deleted_at IS NULL;
CREATE INDEX transactions_transfer_account_idx ON transactions (transfer_account_id) WHERE deleted_at IS NULL;
CREATE INDEX transactions_category_idx ON transactions (category_id) WHERE deleted_at IS NULL;

-- ---------------------------------------------------------------------------------------------
-- Shared recurrence columns (embedded in income_sources and bills):
--   recurrence_frequency, recurrence_interval, recurrence_anchor_date (first occurrence),
--   recurrence_day_of_month, recurrence_second_day (twice-monthly), recurrence_end_date (inclusive).
-- ---------------------------------------------------------------------------------------------
CREATE TABLE income_sources (
    id                       UUID          PRIMARY KEY,
    owner_user_id            UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name                     VARCHAR(80)   NOT NULL,
    type                     VARCHAR(20)   NOT NULL,
    amount                   NUMERIC(19,2) NOT NULL,
    currency                 VARCHAR(3)    NOT NULL,
    amount_basis             VARCHAR(5)    NOT NULL DEFAULT 'NET',
    account_id               UUID          REFERENCES financial_accounts (id),
    category_id              UUID          REFERENCES categories (id),
    recurrence_frequency     VARCHAR(15)   NOT NULL,
    recurrence_interval      SMALLINT      NOT NULL DEFAULT 1,
    recurrence_anchor_date   DATE          NOT NULL,
    recurrence_day_of_month  SMALLINT,
    recurrence_second_day    SMALLINT,
    recurrence_end_date      DATE,
    active                   BOOLEAN       NOT NULL DEFAULT TRUE,
    notes                    VARCHAR(1000),
    deleted_at               TIMESTAMPTZ,
    created_at               TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT income_type CHECK (type IN ('EMPLOYMENT', 'SELF_EMPLOYMENT', 'GOVERNMENT_BENEFIT', 'PENSION', 'INVESTMENT', 'OTHER')),
    CONSTRAINT income_amount_positive CHECK (amount > 0),
    CONSTRAINT income_currency_iso CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT income_amount_basis CHECK (amount_basis IN ('NET', 'GROSS')),
    CONSTRAINT income_frequency CHECK (recurrence_frequency IN
        ('ONCE', 'WEEKLY', 'BIWEEKLY', 'TWICE_MONTHLY', 'MONTHLY', 'QUARTERLY', 'ANNUALLY', 'IRREGULAR')),
    CONSTRAINT income_interval CHECK (recurrence_interval BETWEEN 1 AND 12),
    CONSTRAINT income_days CHECK ((recurrence_day_of_month IS NULL OR recurrence_day_of_month BETWEEN 1 AND 31)
        AND (recurrence_second_day IS NULL OR recurrence_second_day BETWEEN 1 AND 31)),
    CONSTRAINT income_end_after_anchor CHECK (recurrence_end_date IS NULL OR recurrence_end_date >= recurrence_anchor_date)
);
CREATE INDEX income_sources_owner_idx ON income_sources (owner_user_id) WHERE deleted_at IS NULL;

CREATE TABLE income_occurrences (
    id                UUID          PRIMARY KEY,
    income_source_id  UUID          NOT NULL REFERENCES income_sources (id) ON DELETE CASCADE,
    owner_user_id     UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    expected_date     DATE          NOT NULL,
    expected_amount   NUMERIC(19,2) NOT NULL,
    currency          VARCHAR(3)    NOT NULL,
    status            VARCHAR(10)   NOT NULL DEFAULT 'EXPECTED',
    received_amount   NUMERIC(19,2),
    received_on       DATE,
    transaction_id    UUID          REFERENCES transactions (id),
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT income_occ_status CHECK (status IN ('EXPECTED', 'RECEIVED', 'MISSED')),
    CONSTRAINT income_occ_received_shape CHECK (
        (status = 'RECEIVED') = (received_amount IS NOT NULL AND received_on IS NOT NULL)),
    CONSTRAINT income_occ_amounts CHECK (expected_amount > 0 AND (received_amount IS NULL OR received_amount > 0)),
    -- Idempotent generation: one occurrence per source per date.
    CONSTRAINT income_occ_source_date_uq UNIQUE (income_source_id, expected_date)
);
CREATE INDEX income_occ_owner_date_idx ON income_occurrences (owner_user_id, expected_date);
CREATE UNIQUE INDEX income_occ_transaction_uq ON income_occurrences (transaction_id) WHERE transaction_id IS NOT NULL;

CREATE TABLE bills (
    id                       UUID          PRIMARY KEY,
    owner_user_id            UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name                     VARCHAR(80)   NOT NULL,
    amount                   NUMERIC(19,2) NOT NULL,
    currency                 VARCHAR(3)    NOT NULL,
    category_id              UUID          REFERENCES categories (id),
    account_id               UUID          REFERENCES financial_accounts (id),
    recurrence_frequency     VARCHAR(15)   NOT NULL,
    recurrence_interval      SMALLINT      NOT NULL DEFAULT 1,
    recurrence_anchor_date   DATE          NOT NULL,
    recurrence_day_of_month  SMALLINT,
    recurrence_second_day    SMALLINT,
    recurrence_end_date      DATE,
    autopay                  BOOLEAN       NOT NULL DEFAULT FALSE,
    reminder_days_before     SMALLINT      NOT NULL DEFAULT 3,
    status                   VARCHAR(10)   NOT NULL DEFAULT 'ACTIVE',
    notes                    VARCHAR(1000),
    deleted_at               TIMESTAMPTZ,
    created_at               TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT bills_amount_positive CHECK (amount > 0),
    CONSTRAINT bills_currency_iso CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT bills_status CHECK (status IN ('ACTIVE', 'CANCELLED')),
    CONSTRAINT bills_frequency CHECK (recurrence_frequency IN
        ('ONCE', 'WEEKLY', 'BIWEEKLY', 'TWICE_MONTHLY', 'MONTHLY', 'QUARTERLY', 'ANNUALLY', 'IRREGULAR')),
    CONSTRAINT bills_interval CHECK (recurrence_interval BETWEEN 1 AND 12),
    CONSTRAINT bills_days CHECK ((recurrence_day_of_month IS NULL OR recurrence_day_of_month BETWEEN 1 AND 31)
        AND (recurrence_second_day IS NULL OR recurrence_second_day BETWEEN 1 AND 31)),
    CONSTRAINT bills_end_after_anchor CHECK (recurrence_end_date IS NULL OR recurrence_end_date >= recurrence_anchor_date),
    CONSTRAINT bills_reminder_days CHECK (reminder_days_before BETWEEN 0 AND 30)
);
CREATE INDEX bills_owner_idx ON bills (owner_user_id) WHERE deleted_at IS NULL;

-- Stored status is UPCOMING (unpaid), PAID or SKIPPED. DUE and OVERDUE are derived from the
-- due date and the owner's "today" at read time, so they never go stale.
CREATE TABLE bill_occurrences (
    id             UUID          PRIMARY KEY,
    bill_id        UUID          NOT NULL REFERENCES bills (id) ON DELETE CASCADE,
    owner_user_id  UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    due_date       DATE          NOT NULL,
    amount         NUMERIC(19,2) NOT NULL,
    currency       VARCHAR(3)    NOT NULL,
    status         VARCHAR(10)   NOT NULL DEFAULT 'UPCOMING',
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT bill_occ_status CHECK (status IN ('UPCOMING', 'PAID', 'SKIPPED')),
    CONSTRAINT bill_occ_amount_positive CHECK (amount > 0),
    CONSTRAINT bill_occ_bill_date_uq UNIQUE (bill_id, due_date)
);
CREATE INDEX bill_occ_owner_date_idx ON bill_occurrences (owner_user_id, due_date);

CREATE TABLE bill_payments (
    id                  UUID          PRIMARY KEY,
    bill_occurrence_id  UUID          NOT NULL REFERENCES bill_occurrences (id) ON DELETE CASCADE,
    owner_user_id       UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    amount              NUMERIC(19,2) NOT NULL,
    paid_on             DATE          NOT NULL,
    transaction_id      UUID          REFERENCES transactions (id),
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT bill_payments_amount_positive CHECK (amount > 0)
);
CREATE INDEX bill_payments_occurrence_idx ON bill_payments (bill_occurrence_id);
CREATE UNIQUE INDEX bill_payments_transaction_uq ON bill_payments (transaction_id) WHERE transaction_id IS NOT NULL;
