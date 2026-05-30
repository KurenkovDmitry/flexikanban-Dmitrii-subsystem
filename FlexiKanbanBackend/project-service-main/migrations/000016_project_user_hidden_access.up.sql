CREATE TABLE IF NOT EXISTS project_user_hidden (
    project_id UUID NOT NULL,
    user_id UUID NOT NULL,
    hidden_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (project_id, user_id),
    CONSTRAINT project_user_hidden_project_id_fkey
        FOREIGN KEY (project_id) REFERENCES project (id) ON DELETE CASCADE,
    CONSTRAINT project_user_hidden_user_id_fkey
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS project_user_hidden_user_project_idx
ON project_user_hidden (user_id, project_id);

CREATE OR REPLACE FUNCTION project_has_access(p_project_id UUID, p_user_id UUID)
RETURNS BOOLEAN AS $$
    SELECT EXISTS (
        SELECT 1
        FROM project p
        WHERE p.id = p_project_id
          AND p.is_deleted = false
          AND (
                p.user_id = p_user_id
                OR EXISTS (
                    SELECT 1
                    FROM invitation i
                    WHERE i.project_id = p_project_id
                      AND i.invitee_id = p_user_id
                      AND i.is_active = true
                )
          )
          AND NOT EXISTS (
                SELECT 1
                FROM project_user_hidden h
                WHERE h.project_id = p_project_id
                  AND h.user_id = p_user_id
          )
    );
$$ LANGUAGE sql STABLE;
