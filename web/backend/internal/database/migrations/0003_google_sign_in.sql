-- An account signs in with a password, with Google, or with both. Google users
-- are identified by the ID token's subject, never by their email address.
ALTER TABLE auth_users ALTER COLUMN password_hash DROP NOT NULL;
ALTER TABLE auth_users ADD COLUMN google_subject text;
CREATE UNIQUE INDEX auth_users_google_subject_key ON auth_users (google_subject);
ALTER TABLE auth_users ADD CONSTRAINT auth_users_has_credential
    CHECK (password_hash IS NOT NULL OR google_subject IS NOT NULL);

-- Nonces handed out for a Google sign-in and not yet used. Only the SHA-256 is
-- stored.
CREATE TABLE auth_google_nonces (
    nonce_hash bytea       PRIMARY KEY,
    expires_at timestamptz NOT NULL
);
