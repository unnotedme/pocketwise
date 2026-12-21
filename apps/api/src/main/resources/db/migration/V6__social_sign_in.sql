-- Phase 7: sign in with Google or Apple. One row per linked provider account; the provider's subject ("sub") is the
-- stable key, never the email (emails change, and Apple may hide them behind a relay address).
CREATE TABLE user_identities (
    id             UUID         PRIMARY KEY,
    user_id        UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    provider       VARCHAR(20)  NOT NULL,
    subject        VARCHAR(255) NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_used_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT user_identities_provider CHECK (provider IN ('GOOGLE', 'APPLE')),
    CONSTRAINT user_identities_subject_uq UNIQUE (provider, subject)
);
CREATE INDEX user_identities_user_idx ON user_identities (user_id);
