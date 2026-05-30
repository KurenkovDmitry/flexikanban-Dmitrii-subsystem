ALTER TABLE invitation
DROP CONSTRAINT IF EXISTS invitation_invitee_id_key;

ALTER TABLE invitation_token
ALTER COLUMN confirmed_at DROP NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS invitation_token_token_key ON invitation_token (token);

CREATE INDEX IF NOT EXISTS invitation_active_access_idx
ON invitation (project_id, invitee_id)
WHERE is_active = true;

CREATE OR REPLACE FUNCTION project_has_access(p_project_id UUID, p_user_id UUID)
RETURNS BOOLEAN AS $$
    SELECT EXISTS (
        SELECT 1 FROM project p
        WHERE p.id = p_project_id AND p.is_deleted = false AND p.user_id = p_user_id
    ) OR EXISTS (
        SELECT 1
        FROM invitation i
        JOIN project p ON p.id = i.project_id
        WHERE i.project_id = p_project_id
          AND i.invitee_id = p_user_id
          AND i.is_active = true
          AND p.is_deleted = false
    );
$$ LANGUAGE sql STABLE;
