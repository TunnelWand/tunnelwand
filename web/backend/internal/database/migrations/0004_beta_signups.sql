-- The website's beta waiting list: one row per email address, stored
-- lower-cased. Signing up again updates the row.
CREATE TABLE beta_signups (
    email      text        PRIMARY KEY CHECK (octet_length(email) <= 254),
    computer   text        NOT NULL CHECK (computer IN ('Windows', 'Linux', 'Mac')),
    phone      text        NOT NULL CHECK (phone IN ('Android', 'iPhone')),
    model      text        NOT NULL CHECK (char_length(model) <= 80),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL
);
