ALTER TABLE invitation_token
ADD COLUMN IF NOT EXISTS target_project_ids UUID[] NOT NULL DEFAULT ARRAY[]::UUID[];

UPDATE invitation_token
SET target_project_ids = ARRAY[project_id]
WHERE COALESCE(array_length(target_project_ids, 1), 0) = 0
  AND project_id IS NOT NULL;

COMMENT ON COLUMN invitation_token.target_project_ids IS 'Список проектов, которые активируются одним подтверждением приглашения.';
