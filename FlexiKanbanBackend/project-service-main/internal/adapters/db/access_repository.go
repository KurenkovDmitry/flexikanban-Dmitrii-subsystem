package db

import (
	"context"
	"database/sql"

	"github.com/google/uuid"
)

// PostgresAccessRepository provides lightweight access checks.
type PostgresAccessRepository struct {
	conn *sql.DB
}

// NewPostgresAccessRepository constructs access repo.
func NewPostgresAccessRepository(conn *sql.DB) *PostgresAccessRepository {
	return &PostgresAccessRepository{conn: conn}
}

func (r *PostgresAccessRepository) HasProjectAccess(ctx context.Context, projectID, userID uuid.UUID) (bool, error) {
	var ok bool
	if err := r.conn.QueryRowContext(ctx, `SELECT project_has_access($1, $2)`, projectID, userID).Scan(&ok); err != nil {
		return false, err
	}
	return ok, nil
}

func (r *PostgresAccessRepository) HasBoardAccess(ctx context.Context, projectID, boardID, userID uuid.UUID) (bool, error) {
	var ok bool
	if err := r.conn.QueryRowContext(ctx, `
        SELECT EXISTS (
            SELECT 1
            FROM kanban
            WHERE id = $1
              AND project_id = $2
              AND is_deleted = false
              AND project_has_access(project_id, $3)
        )
    `, boardID, projectID, userID).Scan(&ok); err != nil {
		return false, err
	}
	return ok, nil
}

func (r *PostgresAccessRepository) HasTaskAccess(ctx context.Context, projectID, boardID, taskID, userID uuid.UUID) (bool, error) {
	var ok bool
	if err := r.conn.QueryRowContext(ctx, `
        SELECT EXISTS (
            SELECT 1
            FROM kanban_task t
            JOIN kanban k ON k.id = t.kanban_id
            WHERE t.id = $1
              AND k.id = $2
              AND k.project_id = $3
              AND t.is_deleted = false
              AND k.is_deleted = false
              AND project_has_access(k.project_id, $4)
        )
    `, taskID, boardID, projectID, userID).Scan(&ok); err != nil {
		return false, err
	}
	return ok, nil
}
