-- Milestone 3: households, shared records, budgets and savings goals.
--
-- Records (transactions, bills, income sources) always belong to the user who entered them. Marking
-- one SHARED makes it visible, read-only, to the active members of one household; PRIVATE rows are
-- visible to their owner only, and membership never widens that.
-- Plans (budgets, savings goals) belong either to a user (personal) or to a household (joint): any
-- active member may edit a household plan.

-- ---------------------------------------------------------------------------------------------
-- Households and membership. One active household per user in v1 (PRD A1), enforced by a partial
-- unique index; the model allows more later.
-- ---------------------------------------------------------------------------------------------
CREATE TABLE households (
    id                  UUID        PRIMARY KEY,
    name                VARCHAR(80) NOT NULL,
    currency            VARCHAR(3)  NOT NULL,
    created_by_user_id  UUID        REFERENCES users (id) ON DELETE SET NULL,
    deleted_at          TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT households_currency_iso CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT households_name_not_blank CHECK (length(btrim(name)) > 0)
);

CREATE TABLE household_members (
    id            UUID        PRIMARY KEY,
    household_id  UUID        NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    user_id       UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role          VARCHAR(10) NOT NULL,
    status        VARCHAR(10) NOT NULL DEFAULT 'ACTIVE',
    joined_at     TIMESTAMPTZ NOT NULL,
    ended_at      TIMESTAMPTZ,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT household_members_role CHECK (role IN ('OWNER', 'MEMBER')),
    CONSTRAINT household_members_status CHECK (status IN ('ACTIVE', 'LEFT', 'REMOVED')),
    CONSTRAINT household_members_ended_shape CHECK ((status = 'ACTIVE') = (ended_at IS NULL))
);
CREATE UNIQUE INDEX household_members_one_active_uq ON household_members (user_id) WHERE status = 'ACTIVE';
CREATE INDEX household_members_household_idx ON household_members (household_id) WHERE status = 'ACTIVE';

-- Invitations are matched to the invitee by (verified) email address when they sign in; no token is
-- emailed, so a forwarded email can't be used to join.
CREATE TABLE household_invitations (
    id                  UUID         PRIMARY KEY,
    household_id        UUID         NOT NULL REFERENCES households (id) ON DELETE CASCADE,
    email               VARCHAR(320) NOT NULL,
    invited_by_user_id  UUID         REFERENCES users (id) ON DELETE SET NULL,
    status              VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    expires_at          TIMESTAMPTZ  NOT NULL,
    responded_at        TIMESTAMPTZ,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT household_invitations_status CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'REVOKED')),
    CONSTRAINT household_invitations_email_lower CHECK (email = lower(email))
);
CREATE UNIQUE INDEX household_invitations_pending_uq ON household_invitations (household_id, email)
    WHERE status = 'PENDING';
CREATE INDEX household_invitations_email_idx ON household_invitations (email) WHERE status = 'PENDING';

-- ---------------------------------------------------------------------------------------------
-- Ownership on records.
-- ---------------------------------------------------------------------------------------------
ALTER TABLE transactions
    ADD COLUMN ownership    VARCHAR(10) NOT NULL DEFAULT 'PRIVATE',
    ADD COLUMN household_id UUID REFERENCES households (id) ON DELETE SET NULL,
    ADD CONSTRAINT transactions_ownership CHECK (ownership IN ('PRIVATE', 'SHARED')),
    ADD CONSTRAINT transactions_ownership_shape CHECK ((ownership = 'SHARED') = (household_id IS NOT NULL)),
    -- Moving money between your own accounts is never a household expense.
    ADD CONSTRAINT transactions_shared_not_transfer CHECK (ownership = 'PRIVATE' OR direction <> 'TRANSFER');
CREATE INDEX transactions_household_date_idx ON transactions (household_id, transaction_date DESC)
    WHERE deleted_at IS NULL AND household_id IS NOT NULL;

ALTER TABLE bills
    ADD COLUMN ownership           VARCHAR(10) NOT NULL DEFAULT 'PRIVATE',
    ADD COLUMN household_id        UUID REFERENCES households (id) ON DELETE SET NULL,
    -- Who is expected to pay a shared bill; NULL means the bill's owner.
    ADD COLUMN responsible_user_id UUID REFERENCES users (id) ON DELETE SET NULL,
    ADD CONSTRAINT bills_ownership CHECK (ownership IN ('PRIVATE', 'SHARED')),
    ADD CONSTRAINT bills_ownership_shape CHECK ((ownership = 'SHARED') = (household_id IS NOT NULL)),
    ADD CONSTRAINT bills_responsible_shared_only CHECK (responsible_user_id IS NULL OR ownership = 'SHARED');
CREATE INDEX bills_household_idx ON bills (household_id) WHERE deleted_at IS NULL AND household_id IS NOT NULL;

ALTER TABLE income_sources
    ADD COLUMN ownership    VARCHAR(10) NOT NULL DEFAULT 'PRIVATE',
    ADD COLUMN household_id UUID REFERENCES households (id) ON DELETE SET NULL,
    ADD CONSTRAINT income_ownership CHECK (ownership IN ('PRIVATE', 'SHARED')),
    ADD CONSTRAINT income_ownership_shape CHECK ((ownership = 'SHARED') = (household_id IS NOT NULL));
CREATE INDEX income_sources_household_idx ON income_sources (household_id)
    WHERE deleted_at IS NULL AND household_id IS NOT NULL;

-- A household member may record a payment on a shared bill, so the payer can differ from the bill owner.
-- bill_payments.owner_user_id is the payer (who owns the linked transaction).

-- ---------------------------------------------------------------------------------------------
-- Budgets: a monthly limit, overall (category_id NULL) or for one expense category.
-- ---------------------------------------------------------------------------------------------
CREATE TABLE budgets (
    id                  UUID          PRIMARY KEY,
    owner_user_id       UUID          REFERENCES users (id) ON DELETE CASCADE,
    household_id        UUID          REFERENCES households (id) ON DELETE CASCADE,
    created_by_user_id  UUID          REFERENCES users (id) ON DELETE SET NULL,
    category_id         UUID          REFERENCES categories (id),
    amount              NUMERIC(19,2) NOT NULL,
    currency            VARCHAR(3)    NOT NULL,
    warn_at_percent     SMALLINT      NOT NULL DEFAULT 80,
    archived_at         TIMESTAMPTZ,
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT budgets_one_owner CHECK ((owner_user_id IS NULL) <> (household_id IS NULL)),
    CONSTRAINT budgets_amount_positive CHECK (amount > 0),
    CONSTRAINT budgets_currency_iso CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT budgets_warn_percent CHECK (warn_at_percent BETWEEN 1 AND 100)
);
-- One budget per scope + category (NULL category = overall); COALESCE folds NULL into one value.
CREATE UNIQUE INDEX budgets_personal_category_uq ON budgets
    (owner_user_id, COALESCE(category_id, '00000000-0000-0000-0000-000000000000'::uuid))
    WHERE archived_at IS NULL AND owner_user_id IS NOT NULL;
CREATE UNIQUE INDEX budgets_household_category_uq ON budgets
    (household_id, COALESCE(category_id, '00000000-0000-0000-0000-000000000000'::uuid))
    WHERE archived_at IS NULL AND household_id IS NOT NULL;

-- ---------------------------------------------------------------------------------------------
-- Savings goals and the contributions recorded against them.
-- ---------------------------------------------------------------------------------------------
CREATE TABLE savings_goals (
    id                            UUID          PRIMARY KEY,
    owner_user_id                 UUID          REFERENCES users (id) ON DELETE CASCADE,
    household_id                  UUID          REFERENCES households (id) ON DELETE CASCADE,
    created_by_user_id            UUID          REFERENCES users (id) ON DELETE SET NULL,
    name                          VARCHAR(80)   NOT NULL,
    target_amount                 NUMERIC(19,2) NOT NULL,
    currency                      VARCHAR(3)    NOT NULL,
    target_date                   DATE,
    planned_monthly_contribution  NUMERIC(19,2),
    archived_at                   TIMESTAMPTZ,
    created_at                    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at                    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT goals_one_owner CHECK ((owner_user_id IS NULL) <> (household_id IS NULL)),
    CONSTRAINT goals_target_positive CHECK (target_amount > 0),
    CONSTRAINT goals_planned_positive CHECK (planned_monthly_contribution IS NULL OR planned_monthly_contribution > 0),
    CONSTRAINT goals_currency_iso CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT goals_name_not_blank CHECK (length(btrim(name)) > 0)
);
CREATE INDEX savings_goals_owner_idx ON savings_goals (owner_user_id) WHERE archived_at IS NULL;
CREATE INDEX savings_goals_household_idx ON savings_goals (household_id) WHERE archived_at IS NULL;

-- amount > 0 adds to the goal, < 0 is a withdrawal. user_id is who recorded it.
CREATE TABLE savings_contributions (
    id              UUID          PRIMARY KEY,
    goal_id         UUID          NOT NULL REFERENCES savings_goals (id) ON DELETE CASCADE,
    user_id         UUID          REFERENCES users (id) ON DELETE SET NULL,
    amount          NUMERIC(19,2) NOT NULL,
    contributed_on  DATE          NOT NULL,
    note            VARCHAR(200),
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT savings_contributions_nonzero CHECK (amount <> 0)
);
CREATE INDEX savings_contributions_goal_idx ON savings_contributions (goal_id, contributed_on);
