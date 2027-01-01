CREATE TABLE auth_users (
    id                uuid        PRIMARY KEY,
    email             text        NOT NULL,
    username          text        NOT NULL,
    password_hash     text        NOT NULL,
    email_verified_at timestamptz,
    created_at        timestamptz NOT NULL,
    updated_at        timestamptz NOT NULL
);
-- Emails are stored lower-cased by the application.
CREATE UNIQUE INDEX auth_users_email_key ON auth_users (email);
CREATE UNIQUE INDEX auth_users_username_key ON auth_users (lower(username));

CREATE TABLE auth_sessions (
    id           uuid        PRIMARY KEY,
    user_id      uuid        NOT NULL REFERENCES auth_users (id) ON DELETE CASCADE,
    platform     text        NOT NULL,
    ip_address   text        NOT NULL,
    created_at   timestamptz NOT NULL,
    last_used_at timestamptz NOT NULL,
    expires_at   timestamptz NOT NULL,
    revoked_at   timestamptz
);
CREATE INDEX auth_sessions_user_idx ON auth_sessions (user_id);

-- Every refresh token a session has had. Only the SHA-256 is stored. A token
-- with used_at set was already rotated away: presenting it again is reuse.
CREATE TABLE auth_refresh_tokens (
    token_hash bytea       PRIMARY KEY,
    session_id uuid        NOT NULL REFERENCES auth_sessions (id) ON DELETE CASCADE,
    created_at timestamptz NOT NULL,
    used_at    timestamptz
);
CREATE INDEX auth_refresh_tokens_session_idx ON auth_refresh_tokens (session_id);

CREATE TABLE auth_email_tokens (
    token_hash bytea       PRIMARY KEY,
    user_id    uuid        NOT NULL REFERENCES auth_users (id) ON DELETE CASCADE,
    purpose    text        NOT NULL CHECK (purpose IN ('verify_email', 'reset_password')),
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL,
    used_at    timestamptz
);
CREATE INDEX auth_email_tokens_user_idx ON auth_email_tokens (user_id, purpose);

-- Fixed-window counters. key is a hash, so no email address is stored here.
CREATE TABLE auth_rate_limits (
    key          bytea       PRIMARY KEY,
    window_start timestamptz NOT NULL,
    hits         integer     NOT NULL
);
