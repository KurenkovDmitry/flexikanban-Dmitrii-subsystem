ALTER TABLE kanban_task
ADD COLUMN IF NOT EXISTS sub_project_id UUID;

CREATE INDEX IF NOT EXISTS kanban_task_sub_project_idx
ON kanban_task (sub_project_id);
