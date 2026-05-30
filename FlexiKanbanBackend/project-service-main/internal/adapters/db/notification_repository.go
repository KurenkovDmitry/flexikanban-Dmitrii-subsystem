package db

import (
	"context"
	"database/sql"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
	"project-service-main/internal/ports"
)

type PostgresNotificationRepository struct {
	conn *sql.DB
}

func NewPostgresNotificationRepository(conn *sql.DB) ports.NotificationRepository {
	return &PostgresNotificationRepository{conn: conn}
}

func (r *PostgresNotificationRepository) ListCandidates(ctx context.Context, windowHours int, pastHours int) ([]*domain.NotificationCandidate, error) {
	result := make([]*domain.NotificationCandidate, 0, 128)
	if err := r.StreamCandidates(ctx, windowHours, pastHours, 500, func(batch []*domain.NotificationCandidate) error {
		result = append(result, batch...)
		return nil
	}); err != nil {
		return nil, err
	}
	return result, nil
}

func (r *PostgresNotificationRepository) StreamCandidates(
	ctx context.Context,
	windowHours int,
	pastHours int,
	batchSize int,
	yield func([]*domain.NotificationCandidate) error,
) error {
	if batchSize <= 0 {
		batchSize = 500
	}

	rows, err := r.conn.QueryContext(ctx, `
		SELECT
			access_u.user_id,
			COALESCE(CASE
				WHEN u.technical_newsletter_subscribed = true THEN u.email
				ELSE ''
			END, '') AS email,
			p.id AS project_id,
			p.title AS project_title,
			p.task_reminder_frequency,
			k.id AS board_id,
			k.title AS board_title,
			COALESCE(k.status->>'notify_before', k.status->>'notify_before_minutes') AS board_notify_before,
			c.id AS column_id,
			c.title AS column_title,
			COALESCE(c.status->>'notify_before', c.status->>'notify_before_minutes') AS column_notify_before,
			t.id AS task_id,
			t.title AS task_title,
			COALESCE(t.status->>'notify_before', t.status->>'notify_before_minutes') AS task_notify_before,
			tt.end_date AS due_at
		FROM kanban_task t
		JOIN kanban k ON k.id = t.kanban_id AND k.is_deleted = false
		JOIN project p ON p.id = k.project_id AND p.is_deleted = false
		JOIN kanban_task_time tt ON tt.id = t.id
		LEFT JOIN kanban_task_column tc ON tc.id = t.id
		LEFT JOIN columns c ON c.id = tc."column" AND c.is_deleted = false
		JOIN LATERAL (
			SELECT p.user_id AS user_id
			UNION
			SELECT i.invitee_id AS user_id
			FROM invitation i
			WHERE i.project_id = p.id AND i.is_active = true
		) access_u ON true
		JOIN users u ON u.id = access_u.user_id
		WHERE t.is_deleted = false
		  AND tt.end_date IS NOT NULL
		  AND LOWER(COALESCE(t.status->>'done', 'false')) <> 'true'
		  AND u.enabled = true
		  AND u.locked = false
		  AND project_has_access(p.id, access_u.user_id)
		  AND tt.end_date <= NOW() + make_interval(hours => $1)
		  AND tt.end_date >= NOW() - make_interval(hours => $2)
		ORDER BY access_u.user_id ASC, tt.end_date ASC, t.id ASC
	`, windowHours, pastHours)
	if err != nil {
		return err
	}
	defer rows.Close()

	batch := make([]*domain.NotificationCandidate, 0, batchSize)
	for rows.Next() {
		item, err := scanNotificationCandidate(rows)
		if err != nil {
			return err
		}
		batch = append(batch, item)
		if len(batch) >= batchSize {
			if err := yield(batch); err != nil {
				return err
			}
			batch = make([]*domain.NotificationCandidate, 0, batchSize)
		}
	}
	if err := rows.Err(); err != nil {
		return err
	}
	if len(batch) > 0 {
		if err := yield(batch); err != nil {
			return err
		}
	}
	return nil
}

func scanNotificationCandidate(scanner interface {
	Scan(dest ...any) error
}) (*domain.NotificationCandidate, error) {
	var (
		item domain.NotificationCandidate

		projectNotify sql.NullString
		boardNotify   sql.NullString
		columnIDRaw   sql.NullString
		columnTitle   sql.NullString
		columnNotify  sql.NullString
		taskNotify    sql.NullString
	)

	if err := scanner.Scan(
		&item.UserID,
		&item.Email,
		&item.ProjectID,
		&item.ProjectTitle,
		&projectNotify,
		&item.BoardID,
		&item.BoardTitle,
		&boardNotify,
		&columnIDRaw,
		&columnTitle,
		&columnNotify,
		&item.TaskID,
		&item.TaskTitle,
		&taskNotify,
		&item.DueAt,
	); err != nil {
		return nil, err
	}

	if projectNotify.Valid && projectNotify.String != "" {
		item.ProjectNotifyBefore = &projectNotify.String
	}
	if boardNotify.Valid && boardNotify.String != "" {
		item.BoardNotifyBefore = &boardNotify.String
	}
	if columnIDRaw.Valid && columnIDRaw.String != "" {
		if parsed, err := uuid.Parse(columnIDRaw.String); err == nil {
			item.ColumnID = &parsed
		}
	}
	if columnTitle.Valid && columnTitle.String != "" {
		item.ColumnTitle = &columnTitle.String
	}
	if columnNotify.Valid && columnNotify.String != "" {
		item.ColumnNotifyBefore = &columnNotify.String
	}
	if taskNotify.Valid && taskNotify.String != "" {
		item.TaskNotifyBefore = &taskNotify.String
	}

	return &item, nil
}
