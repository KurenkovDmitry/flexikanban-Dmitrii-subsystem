package db

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/lib/pq"
	"project-service-main/internal/domain"
	"project-service-main/internal/ports"
)

// PostgresInvitationRepository persists project invitations.
type PostgresInvitationRepository struct {
	conn *sql.DB
}

func NewPostgresInvitationRepository(conn *sql.DB) ports.InvitationRepository {
	return &PostgresInvitationRepository{conn: conn}
}

func (r *PostgresInvitationRepository) UpsertInvitation(ctx context.Context, inviteeID uuid.UUID, inviterID uuid.UUID, projectID uuid.UUID, accessRights map[string]interface{}) error {
	if inviteeID == uuid.Nil || inviterID == uuid.Nil || projectID == uuid.Nil {
		return domain.ErrInvalidInput
	}

	var active bool
	err := r.conn.QueryRowContext(ctx, `
        SELECT is_active
        FROM invitation
        WHERE invitee_id = $1 AND inviter_id = $2 AND project_id = $3
    `, inviteeID, inviterID, projectID).Scan(&active)
	if err == nil && active {
		return domain.ErrAlreadyExists
	}
	if err != nil && !errors.Is(err, sql.ErrNoRows) {
		return err
	}

	payload, err := json.Marshal(accessRights)
	if err != nil {
		return domain.ErrInvalidInput
	}

	_, err = r.conn.ExecContext(ctx, `
        INSERT INTO invitation (invitee_id, inviter_id, project_id, access_rights, is_active)
        VALUES ($1, $2, $3, $4, false)
        ON CONFLICT (invitee_id, inviter_id, project_id)
        DO UPDATE SET access_rights = EXCLUDED.access_rights, is_active = false
    `, inviteeID, inviterID, projectID, nullableJSON(payload))
	if err != nil {
		return err
	}
	return nil
}

func (r *PostgresInvitationRepository) DeleteTokens(ctx context.Context, inviteeID uuid.UUID, inviterID uuid.UUID, projectID uuid.UUID) error {
	_, err := r.conn.ExecContext(ctx, `
        DELETE FROM invitation_token
        WHERE invitee_id = $1 AND inviter_id = $2 AND project_id = $3
    `, inviteeID, inviterID, projectID)
	return err
}

func (r *PostgresInvitationRepository) CreateToken(ctx context.Context, token *domain.InvitationToken) error {
	if token == nil || token.ID == uuid.Nil || token.InviteeID == uuid.Nil || token.InviterID == uuid.Nil || token.ProjectID == uuid.Nil || token.Token == "" {
		return domain.ErrInvalidInput
	}
	targetProjectIDs := token.ScopeProjectIDs()
	if len(targetProjectIDs) == 0 {
		return domain.ErrInvalidInput
	}

	_, err := r.conn.ExecContext(ctx, `
        INSERT INTO invitation_token (invitation_token_pkey, invitee_id, inviter_id, project_id, target_project_ids, token, confirmed_at, created_at, expires_at)
        VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)
    `,
		token.ID,
		token.InviteeID,
		token.InviterID,
		token.ProjectID,
		pq.Array(targetProjectIDs),
		token.Token,
		nullableTime(token.ConfirmedAt),
		token.CreatedAt,
		token.ExpiresAt,
	)
	if err != nil {
		return err
	}
	return nil
}

func (r *PostgresInvitationRepository) GetTokenByValue(ctx context.Context, token string) (*domain.InvitationToken, error) {
	row := r.conn.QueryRowContext(ctx, `
        SELECT invitation_token_pkey, invitee_id, inviter_id, project_id, target_project_ids, token, confirmed_at, created_at, expires_at
        FROM invitation_token
        WHERE token = $1
    `, token)

	var record domain.InvitationToken
	var confirmedAt sql.NullTime
	var targetProjectIDs []uuid.UUID
	if err := row.Scan(
		&record.ID,
		&record.InviteeID,
		&record.InviterID,
		&record.ProjectID,
		pq.Array(&targetProjectIDs),
		&record.Token,
		&confirmedAt,
		&record.CreatedAt,
		&record.ExpiresAt,
	); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, domain.ErrNotFound
		}
		return nil, err
	}
	if confirmedAt.Valid {
		record.ConfirmedAt = &confirmedAt.Time
	}
	record.TargetProjectIDs = targetProjectIDs
	return &record, nil
}

func (r *PostgresInvitationRepository) ConfirmInvitation(ctx context.Context, token string, inviteeID uuid.UUID, confirmedAt time.Time) (*domain.InvitationToken, error) {
	if strings.TrimSpace(token) == "" || inviteeID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}
	tx, err := r.conn.BeginTx(ctx, nil)
	if err != nil {
		return nil, err
	}
	defer func() {
		_ = tx.Rollback()
	}()

	var record domain.InvitationToken
	var existingConfirmed sql.NullTime
	var targetProjectIDs []uuid.UUID
	row := tx.QueryRowContext(ctx, `
        SELECT invitation_token_pkey, invitee_id, inviter_id, project_id, target_project_ids, token, confirmed_at, created_at, expires_at
        FROM invitation_token
        WHERE token = $1
        FOR UPDATE
    `, token)
	if err := row.Scan(
		&record.ID,
		&record.InviteeID,
		&record.InviterID,
		&record.ProjectID,
		pq.Array(&targetProjectIDs),
		&record.Token,
		&existingConfirmed,
		&record.CreatedAt,
		&record.ExpiresAt,
	); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, domain.ErrNotFound
		}
		return nil, err
	}
	record.TargetProjectIDs = targetProjectIDs

	if existingConfirmed.Valid {
		return nil, domain.ErrAlreadyExists
	}
	if confirmedAt.After(record.ExpiresAt) {
		return nil, domain.ErrInvalidInput
	}
	if record.InviteeID != inviteeID {
		matched, err := invitationEmailsMatch(ctx, tx, record.InviteeID, inviteeID)
		if err != nil {
			return nil, err
		}
		if !matched {
			return nil, domain.ErrForbidden
		}
		if err := reassignInvitationInvitee(ctx, tx, record, inviteeID); err != nil {
			return nil, err
		}
		record.InviteeID = inviteeID
	}

	var projectExists bool
	if err := tx.QueryRowContext(ctx, `
        SELECT EXISTS (
            SELECT 1
            FROM project
            WHERE id = $1 AND is_deleted = false
        )
    `, record.ProjectID).Scan(&projectExists); err != nil {
		return nil, err
	}
	if !projectExists {
		return nil, domain.ErrNotFound
	}

	targetScope := record.ScopeProjectIDs()
	result, err := tx.ExecContext(ctx, `
        UPDATE invitation
        SET is_active = true
        WHERE invitee_id = $1 AND inviter_id = $2 AND project_id = ANY($3)
    `, record.InviteeID, record.InviterID, pq.Array(targetScope))
	if err != nil {
		return nil, err
	}
	rows, err := result.RowsAffected()
	if err != nil {
		return nil, err
	}
	if rows == 0 {
		return nil, domain.ErrNotFound
	}

	if _, err := tx.ExecContext(ctx, `
        DELETE FROM project_user_hidden
        WHERE project_id = ANY($1) AND user_id = $2
    `, pq.Array(targetScope), record.InviteeID); err != nil {
		return nil, err
	}

	if _, err := tx.ExecContext(ctx, `
        UPDATE invitation_token
        SET confirmed_at = $1
        WHERE invitation_token_pkey = $2
    `, confirmedAt, record.ID); err != nil {
		return nil, err
	}

	if err := tx.Commit(); err != nil {
		return nil, err
	}

	record.ConfirmedAt = &confirmedAt
	return &record, nil
}

func invitationEmailsMatch(ctx context.Context, tx *sql.Tx, leftUserID uuid.UUID, rightUserID uuid.UUID) (bool, error) {
	leftEmail, err := lookupUserEmail(ctx, tx, leftUserID)
	if err != nil {
		return false, err
	}
	rightEmail, err := lookupUserEmail(ctx, tx, rightUserID)
	if err != nil {
		return false, err
	}
	if leftEmail == "" || rightEmail == "" {
		return false, nil
	}
	return leftEmail == rightEmail, nil
}

func lookupUserEmail(ctx context.Context, tx *sql.Tx, userID uuid.UUID) (string, error) {
	if tx == nil || userID == uuid.Nil {
		return "", nil
	}

	var email sql.NullString
	err := tx.QueryRowContext(ctx, `
        SELECT email
        FROM users
        WHERE id = $1
    `, userID).Scan(&email)
	if err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return "", nil
		}
		return "", err
	}
	return strings.TrimSpace(strings.ToLower(email.String)), nil
}

func reassignInvitationInvitee(ctx context.Context, tx *sql.Tx, record domain.InvitationToken, inviteeID uuid.UUID) error {
	if tx == nil || inviteeID == uuid.Nil || record.InviteeID == uuid.Nil {
		return domain.ErrInvalidInput
	}
	if record.InviteeID == inviteeID {
		return nil
	}

	var accessRights []byte
	var isActive bool
	err := tx.QueryRowContext(ctx, `
        SELECT access_rights, is_active
        FROM invitation
        WHERE invitee_id = $1 AND inviter_id = $2 AND project_id = $3
        FOR UPDATE
    `, record.InviteeID, record.InviterID, record.ProjectID).Scan(&accessRights, &isActive)
	if err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return domain.ErrNotFound
		}
		return err
	}

	if _, err := tx.ExecContext(ctx, `
        INSERT INTO invitation (invitee_id, inviter_id, project_id, access_rights, is_active)
        VALUES ($1, $2, $3, $4, $5)
        ON CONFLICT (invitee_id, inviter_id, project_id)
        DO UPDATE SET access_rights = EXCLUDED.access_rights, is_active = invitation.is_active OR EXCLUDED.is_active
    `, inviteeID, record.InviterID, record.ProjectID, accessRights, isActive); err != nil {
		return err
	}

	if _, err := tx.ExecContext(ctx, `
        DELETE FROM invitation
        WHERE invitee_id = $1 AND inviter_id = $2 AND project_id = $3
    `, record.InviteeID, record.InviterID, record.ProjectID); err != nil {
		return err
	}

	if _, err := tx.ExecContext(ctx, `
        UPDATE invitation_token
        SET invitee_id = $1
        WHERE invitation_token_pkey = $2
    `, inviteeID, record.ID); err != nil {
		return err
	}

	return nil
}
