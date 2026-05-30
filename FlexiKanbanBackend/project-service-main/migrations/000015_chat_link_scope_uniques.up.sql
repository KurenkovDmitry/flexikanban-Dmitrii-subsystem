WITH ranked_project AS (
    SELECT id,
           ROW_NUMBER() OVER (
               PARTITION BY project_id
               ORDER BY CASE WHEN chat_id = project_id::text THEN 0 ELSE 1 END,
                        created_at,
                        id
           ) AS rn
    FROM chat_link
    WHERE chat_type = 'project'
      AND board_id IS NULL
      AND task_id IS NULL
),
ranked_board AS (
    SELECT id,
           ROW_NUMBER() OVER (
               PARTITION BY board_id
               ORDER BY CASE WHEN chat_id = board_id::text THEN 0 ELSE 1 END,
                        created_at,
                        id
           ) AS rn
    FROM chat_link
    WHERE chat_type = 'kanban'
      AND board_id IS NOT NULL
      AND task_id IS NULL
),
ranked_task AS (
    SELECT id,
           ROW_NUMBER() OVER (
               PARTITION BY task_id
               ORDER BY CASE WHEN chat_id = task_id::text THEN 0 ELSE 1 END,
                        created_at,
                        id
           ) AS rn
    FROM chat_link
    WHERE chat_type = 'task'
      AND task_id IS NOT NULL
)
DELETE FROM chat_link cl
USING (
    SELECT id FROM ranked_project WHERE rn > 1
    UNION ALL
    SELECT id FROM ranked_board WHERE rn > 1
    UNION ALL
    SELECT id FROM ranked_task WHERE rn > 1
) duplicates
WHERE cl.id = duplicates.id;

CREATE UNIQUE INDEX IF NOT EXISTS "chat_link_project_scope_key"
ON "chat_link" ("project_id")
WHERE chat_type = 'project' AND board_id IS NULL AND task_id IS NULL;

CREATE UNIQUE INDEX IF NOT EXISTS "chat_link_board_scope_key"
ON "chat_link" ("board_id")
WHERE chat_type = 'kanban' AND board_id IS NOT NULL AND task_id IS NULL;

CREATE UNIQUE INDEX IF NOT EXISTS "chat_link_task_scope_key"
ON "chat_link" ("task_id")
WHERE chat_type = 'task' AND task_id IS NOT NULL;
