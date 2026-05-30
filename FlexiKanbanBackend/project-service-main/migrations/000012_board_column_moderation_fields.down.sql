ALTER TABLE kanban
    DROP COLUMN IF EXISTS title_moderated,
    DROP COLUMN IF EXISTS comment_moderated,
    DROP COLUMN IF EXISTS title_moderated_at,
    DROP COLUMN IF EXISTS comment_moderated_at;

ALTER TABLE columns
    DROP COLUMN IF EXISTS title_moderated,
    DROP COLUMN IF EXISTS comment_moderated,
    DROP COLUMN IF EXISTS title_moderated_at,
    DROP COLUMN IF EXISTS comment_moderated_at;
