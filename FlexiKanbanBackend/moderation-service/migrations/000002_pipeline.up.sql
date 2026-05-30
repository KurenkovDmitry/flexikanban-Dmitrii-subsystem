CREATE TABLE IF NOT EXISTS moderation_state (
    source_service TEXT NOT NULL,
    entity_type TEXT NOT NULL,
    entity_id TEXT NOT NULL,
    field_name TEXT NOT NULL,
    raw_text TEXT NOT NULL,
    moderated_text TEXT NOT NULL,
    clean BOOLEAN NOT NULL DEFAULT TRUE,
    warnings JSONB,
    metadata JSONB,
    lexicon_version BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (source_service, entity_type, entity_id, field_name)
);

CREATE TABLE IF NOT EXISTS moderation_meta (
    key TEXT PRIMARY KEY,
    value TEXT NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS moderation_state_updated_idx
    ON moderation_state (updated_at DESC);
