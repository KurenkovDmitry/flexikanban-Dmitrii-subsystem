DROP INDEX IF EXISTS kanban_task_sub_project_idx;

ALTER TABLE kanban_task
DROP COLUMN IF EXISTS sub_project_id;
