ALTER TABLE kanban_task_files
    DROP COLUMN IF EXISTS moderation_hash,
    DROP COLUMN IF EXISTS moderation_pending,
    DROP COLUMN IF EXISTS needs_blur;

ALTER TABLE kanban_file
    DROP COLUMN IF EXISTS moderation_hash,
    DROP COLUMN IF EXISTS moderation_pending,
    DROP COLUMN IF EXISTS needs_blur;

ALTER TABLE project_file
    DROP COLUMN IF EXISTS moderation_hash,
    DROP COLUMN IF EXISTS moderation_pending,
    DROP COLUMN IF EXISTS needs_blur;

ALTER TABLE project
    DROP COLUMN IF EXISTS avatar_moderation_hash,
    DROP COLUMN IF EXISTS avatar_moderation_pending,
    DROP COLUMN IF EXISTS avatar_needs_blur;
