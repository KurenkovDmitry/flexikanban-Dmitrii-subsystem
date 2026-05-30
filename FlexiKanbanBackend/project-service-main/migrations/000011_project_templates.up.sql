CREATE TABLE IF NOT EXISTS project_template (
    id UUID PRIMARY KEY,
    author_id UUID NOT NULL,
    name TEXT NOT NULL,
    who_can_use UUID ARRAY,
    description TEXT,
    comment TEXT,
    structure JSONB,
    status JSONB
);
