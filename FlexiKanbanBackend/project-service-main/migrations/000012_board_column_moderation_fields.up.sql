ALTER TABLE kanban
    ADD COLUMN IF NOT EXISTS title_moderated TEXT,
    ADD COLUMN IF NOT EXISTS comment_moderated TEXT,
    ADD COLUMN IF NOT EXISTS title_moderated_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS comment_moderated_at TIMESTAMPTZ;

ALTER TABLE columns
    ADD COLUMN IF NOT EXISTS title_moderated TEXT,
    ADD COLUMN IF NOT EXISTS comment_moderated TEXT,
    ADD COLUMN IF NOT EXISTS title_moderated_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS comment_moderated_at TIMESTAMPTZ;
