CREATE TABLE owners (
    id UUID PRIMARY KEY,
    username TEXT NOT NULL UNIQUE,
    password_hash TEXT NOT NULL,
    created_at BIGINT NOT NULL
);

CREATE TABLE devices (
    id UUID PRIMARY KEY,
    name TEXT NOT NULL,
    token_hash TEXT NOT NULL UNIQUE,
    created_at BIGINT NOT NULL,
    last_seen_at BIGINT,
    revoked_at BIGINT
);

CREATE TABLE pairing_sessions (
    id UUID PRIMARY KEY,
    device_code_hash TEXT NOT NULL UNIQUE,
    user_code TEXT NOT NULL UNIQUE,
    device_name TEXT NOT NULL,
    status TEXT NOT NULL,
    created_at BIGINT NOT NULL,
    expires_at BIGINT NOT NULL,
    approved_at BIGINT,
    consumed_at BIGINT,
    device_id UUID REFERENCES devices(id)
);

CREATE INDEX pairing_sessions_expires_at_idx ON pairing_sessions(expires_at);

CREATE TABLE settings (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    version INTEGER NOT NULL,
    playlists JSONB NOT NULL,
    updated_at BIGINT NOT NULL
);

INSERT INTO settings (id, version, playlists, updated_at)
VALUES (1, 1, '[]'::jsonb, (EXTRACT(EPOCH FROM now()) * 1000)::BIGINT);
