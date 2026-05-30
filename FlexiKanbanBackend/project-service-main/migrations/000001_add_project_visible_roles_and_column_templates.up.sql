DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.tables
        WHERE table_schema = 'public' AND table_name = 'project'
    ) THEN
        ALTER TABLE project
            ADD COLUMN IF NOT EXISTS visible_for_roles TEXT[];
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS column_template (
    id UUID PRIMARY KEY,
    author_id UUID NOT NULL,
    name TEXT NOT NULL,
    who_can_use UUID ARRAY,
    description TEXT,
    comment TEXT,
    structure JSONB,
    status JSONB
);
