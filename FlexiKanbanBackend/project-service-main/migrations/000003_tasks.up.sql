CREATE TABLE IF NOT EXISTS kanban_task (
    id UUID PRIMARY KEY,
    kanban_id UUID NOT NULL,
    title TEXT NOT NULL,
    description TEXT,
    performings JSONB[],
    performings_img TEXT[],
    is_deleted BOOLEAN NOT NULL DEFAULT false,
    status JSONB,
    comment TEXT,
    visible_for_roles TEXT[],
    parent_tasks_id UUID[],
    priority TEXT,
    sprint JSONB,
    difficulty_of_implementation TEXT,
    color_indication TEXT
);

CREATE INDEX IF NOT EXISTS kanban_task_index_0 ON kanban_task (title);
CREATE INDEX IF NOT EXISTS kanban_task_index_1 ON kanban_task (description);

CREATE TABLE IF NOT EXISTS kanban_task_column (
    id UUID PRIMARY KEY,
    "column" UUID NOT NULL
);

CREATE TABLE IF NOT EXISTS kanban_task_files (
    id UUID PRIMARY KEY,
    kanban_task_id UUID NOT NULL,
    file_url TEXT NOT NULL,
    file_type TEXT NOT NULL,
    uploaded_at TIMESTAMP NOT NULL
);
