DROP FUNCTION IF EXISTS project_has_access(UUID, UUID);

DROP INDEX IF EXISTS invitation_active_access_idx;
DROP INDEX IF EXISTS invitation_token_token_key;

ALTER TABLE invitation_token
ALTER COLUMN confirmed_at SET NOT NULL;

ALTER TABLE invitation
ADD CONSTRAINT invitation_invitee_id_key UNIQUE (invitee_id);
