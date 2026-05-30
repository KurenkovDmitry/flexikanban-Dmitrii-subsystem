CREATE TABLE IF NOT EXISTS lexicon_terms (
    id UUID PRIMARY KEY,
    term TEXT NOT NULL,
    normalized TEXT NOT NULL UNIQUE,
    severity TEXT NOT NULL,
    source TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS term_reports (
    term_normalized TEXT NOT NULL,
    user_id UUID NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    PRIMARY KEY (term_normalized, user_id)
);

CREATE TABLE IF NOT EXISTS image_hashes (
    id UUID PRIMARY KEY,
    hash TEXT NOT NULL UNIQUE,
    source TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS image_reports (
    hash TEXT NOT NULL,
    user_id UUID NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    PRIMARY KEY (hash, user_id)
);
