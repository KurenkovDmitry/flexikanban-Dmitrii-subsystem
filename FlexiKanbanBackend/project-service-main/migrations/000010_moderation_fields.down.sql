ALTER TABLE project
    DROP COLUMN IF EXISTS title_moderated,
    DROP COLUMN IF EXISTS comment_moderated,
    DROP COLUMN IF EXISTS title_moderated_at,
    DROP COLUMN IF EXISTS comment_moderated_at;

ALTER TABLE kanban_task
    DROP COLUMN IF EXISTS title_moderated,
    DROP COLUMN IF EXISTS description_moderated,
    DROP COLUMN IF EXISTS comment_moderated,
    DROP COLUMN IF EXISTS title_moderated_at,
    DROP COLUMN IF EXISTS description_moderated_at,
    DROP COLUMN IF EXISTS comment_moderated_at;
