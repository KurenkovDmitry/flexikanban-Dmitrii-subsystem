ALTER TABLE project
    DROP COLUMN IF EXISTS updated_at,
    DROP COLUMN IF EXISTS created_at;
