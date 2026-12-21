-- Phase 5: reminders and notifications. A notification is the in-app record; each external channel (email,
-- mobile push, web push) gets its own delivery row with retries. Idempotency: one notification per user and key
-- (e.g. "bill-due:<occurrence id>"), one delivery per notification and channel.

CREATE TABLE notifications (
    id               UUID         PRIMARY KEY,
    user_id          UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    type             VARCHAR(40)  NOT NULL,
    idempotency_key  VARCHAR(160) NOT NULL,
    title            VARCHAR(160) NOT NULL,
    body             VARCHAR(500) NOT NULL,
    link             VARCHAR(200),
    -- False when the user turned the in-app list off for this type; the row still guards idempotency.
    in_app           BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    read_at          TIMESTAMPTZ,
    CONSTRAINT notifications_type CHECK (type IN ('BILL_DUE', 'BILL_PAST_DUE', 'PAYDAY', 'BUDGET_NEARING',
        'BUDGET_OVER', 'BANK_ATTENTION', 'HOUSEHOLD_INVITATION')),
    -- Links are app-relative paths only, never external URLs.
    CONSTRAINT notifications_link CHECK (link IS NULL OR link ~ '^/[a-z0-9/_-]*$')
);
CREATE UNIQUE INDEX notifications_user_key_uq ON notifications (user_id, idempotency_key);
CREATE INDEX notifications_user_created_idx ON notifications (user_id, created_at DESC) WHERE in_app;
CREATE INDEX notifications_unread_idx ON notifications (user_id) WHERE in_app AND read_at IS NULL;

CREATE TABLE notification_deliveries (
    id               UUID         PRIMARY KEY,
    notification_id  UUID         NOT NULL REFERENCES notifications (id) ON DELETE CASCADE,
    user_id          UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    channel          VARCHAR(20)  NOT NULL,
    status           VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    attempts         INTEGER      NOT NULL DEFAULT 0,
    next_attempt_at  TIMESTAMPTZ  NOT NULL,
    last_error       VARCHAR(80),
    sent_at          TIMESTAMPTZ,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT deliveries_channel CHECK (channel IN ('EMAIL', 'PUSH', 'WEB_PUSH')),
    CONSTRAINT deliveries_status CHECK (status IN ('PENDING', 'SENT', 'FAILED', 'SKIPPED')),
    CONSTRAINT deliveries_attempts CHECK (attempts >= 0)
);
CREATE UNIQUE INDEX deliveries_notification_channel_uq ON notification_deliveries (notification_id, channel);
CREATE INDEX deliveries_due_idx ON notification_deliveries (next_attempt_at) WHERE status = 'PENDING';

-- Only the user's changes from the defaults are stored.
CREATE TABLE notification_preferences (
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    type        VARCHAR(40) NOT NULL,
    channel     VARCHAR(20) NOT NULL,
    enabled     BOOLEAN     NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, type, channel),
    CONSTRAINT preferences_channel CHECK (channel IN ('IN_APP', 'EMAIL', 'PUSH', 'WEB_PUSH'))
);

CREATE TABLE notification_settings (
    user_id          UUID        PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    bill_lead_days   SMALLINT    NOT NULL DEFAULT 3,
    -- Local times in the user's timezone; external deliveries wait until quiet hours end.
    quiet_start      TIME,
    quiet_end        TIME,
    last_checked_at  TIMESTAMPTZ,
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT settings_lead_days CHECK (bill_lead_days BETWEEN 0 AND 14),
    CONSTRAINT settings_quiet_pair CHECK ((quiet_start IS NULL) = (quiet_end IS NULL))
);

-- A device (FCM registration token) or browser (Web Push endpoint) belongs to whoever registered it last.
CREATE TABLE push_subscriptions (
    id            UUID          PRIMARY KEY,
    user_id       UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    kind          VARCHAR(20)   NOT NULL,
    token         VARCHAR(1000) NOT NULL,
    p256dh        VARCHAR(200),
    auth_secret   VARCHAR(100),
    platform      VARCHAR(20)   NOT NULL,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    last_used_at  TIMESTAMPTZ,
    CONSTRAINT push_kind CHECK (kind IN ('FCM', 'WEB_PUSH')),
    CONSTRAINT push_platform CHECK (platform IN ('IOS', 'ANDROID', 'WEB')),
    CONSTRAINT push_keys CHECK ((kind = 'WEB_PUSH') = (p256dh IS NOT NULL AND auth_secret IS NOT NULL)),
    CONSTRAINT push_web_endpoint CHECK (kind <> 'WEB_PUSH' OR token ~ '^https://')
);
CREATE UNIQUE INDEX push_kind_token_uq ON push_subscriptions (kind, token);
CREATE INDEX push_user_idx ON push_subscriptions (user_id);
