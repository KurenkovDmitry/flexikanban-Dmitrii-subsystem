ALTER TABLE project
    ADD COLUMN IF NOT EXISTS title_moderated TEXT,
    ADD COLUMN IF NOT EXISTS comment_moderated TEXT,
    ADD COLUMN IF NOT EXISTS title_moderated_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS comment_moderated_at TIMESTAMPTZ;

ALTER TABLE kanban_task
    ADD COLUMN IF NOT EXISTS title_moderated TEXT,
    ADD COLUMN IF NOT EXISTS description_moderated TEXT,
    ADD COLUMN IF NOT EXISTS comment_moderated TEXT,
    ADD COLUMN IF NOT EXISTS title_moderated_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS description_moderated_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS comment_moderated_at TIMESTAMPTZ;
