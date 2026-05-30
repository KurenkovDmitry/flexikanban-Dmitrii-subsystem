DROP TABLE IF EXISTS column_template;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.tables
        WHERE table_schema = 'public' AND table_name = 'project'
    ) THEN
        ALTER TABLE project
            DROP COLUMN IF EXISTS visible_for_roles;
    END IF;
END $$;
