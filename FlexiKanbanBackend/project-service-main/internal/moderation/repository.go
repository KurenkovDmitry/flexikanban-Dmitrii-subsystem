package moderation

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"strings"
	"time"

	"github.com/google/uuid"
)

type Repository struct {
	db *sql.DB
}

type AppliedEvent struct {
	EventType string
	ProjectID uuid.UUID
	BoardID   uuid.UUID
	EntityID  uuid.UUID
	ActorID   uuid.UUID
}

func NewRepository(db *sql.DB) *Repository {
	return &Repository{db: db}
}

func (r *Repository) ApplyResult(ctx context.Context, result Result) (*AppliedEvent, error) {
	if strings.TrimSpace(result.Status) != StatusReady {
		return nil, nil
	}
	entityID, err := uuid.Parse(strings.TrimSpace(result.EntityID))
	if err != nil {
		return nil, fmt.Errorf("invalid moderation entity id: %w", err)
	}
	moderatedAt := result.ModeratedAt
	if moderatedAt.IsZero() {
		moderatedAt = time.Now().UTC()
	}

	var event *AppliedEvent
	payloadType := strings.ToLower(strings.TrimSpace(result.PayloadType))
	if payloadType == "" {
		if strings.TrimSpace(result.ImageHash) != "" || strings.TrimSpace(result.ImageStatus) != "" {
			payloadType = PayloadTypeImage
		} else {
			payloadType = PayloadTypeText
		}
	}

	switch payloadType {
	case PayloadTypeImage:
		event, err = r.applyImageResult(
			ctx,
			strings.TrimSpace(result.EntityType),
			entityID,
			strings.TrimSpace(result.FieldName),
			result.NeedsBlur,
			strings.TrimSpace(result.ImageHash),
		)
	default:
		switch strings.TrimSpace(result.EntityType) {
		case EntityTypeProject:
			event, err = r.applyProjectResult(ctx, entityID, strings.TrimSpace(result.FieldName), result.ModeratedText, moderatedAt)
		case EntityTypeTask:
			event, err = r.applyTaskResult(ctx, entityID, strings.TrimSpace(result.FieldName), result.ModeratedText, moderatedAt)
		case EntityTypeBoard:
			event, err = r.applyBoardResult(ctx, entityID, strings.TrimSpace(result.FieldName), result.ModeratedText, moderatedAt)
		case EntityTypeColumn:
			event, err = r.applyColumnResult(ctx, entityID, strings.TrimSpace(result.FieldName), result.ModeratedText, moderatedAt)
		default:
			return nil, nil
		}
	}
	if err != nil || event == nil {
		return event, err
	}
	event.ActorID = moderationActorID(result.Metadata)
	return event, nil
}

func (r *Repository) applyImageResult(ctx context.Context, entityType string, entityID uuid.UUID, field string, needsBlur bool, imageHash string) (*AppliedEvent, error) {
	switch entityType {
	case EntityTypeProject:
		if field != FieldProjectAvatar {
			return nil, nil
		}
		return projectModerationEvent(r.db.QueryRowContext(ctx, `
            UPDATE project
            SET avatar_needs_blur = $2,
                avatar_moderation_pending = false
            WHERE id = $1
              AND ($3 = '' OR avatar_moderation_hash = $3)
            RETURNING id
        `, entityID, needsBlur, imageHash))
	case EntityTypeProjectFile:
		if field != FieldProjectFile {
			return nil, nil
		}
		return projectModerationEvent(r.db.QueryRowContext(ctx, `
            UPDATE project_file
            SET needs_blur = $2,
                moderation_pending = false
            WHERE id = $1
              AND ($3 = '' OR moderation_hash = $3)
            RETURNING project_id
        `, entityID, needsBlur, imageHash))
	case EntityTypeBoardFile:
		if field != FieldBoardFile {
			return nil, nil
		}
		return boardModerationEvent(r.db.QueryRowContext(ctx, `
            UPDATE kanban_file kf
            SET needs_blur = $2,
                moderation_pending = false
            FROM kanban k
            WHERE kf.id = $1
              AND k.id = kf.kanban_id
              AND ($3 = '' OR kf.moderation_hash = $3)
            RETURNING k.id, k.project_id
        `, entityID, needsBlur, imageHash))
	case EntityTypeTaskFile:
		if field != FieldTaskFile {
			return nil, nil
		}
		return taskModerationEvent(r.db.QueryRowContext(ctx, `
            UPDATE kanban_task_files tf
            SET needs_blur = $2,
                moderation_pending = false
            FROM kanban_task t
            JOIN kanban k ON k.id = t.kanban_id
            WHERE tf.id = $1
              AND t.id = tf.kanban_task_id
              AND ($3 = '' OR tf.moderation_hash = $3)
            RETURNING t.id, k.id, k.project_id
        `, entityID, needsBlur, imageHash))
	default:
		return nil, nil
	}
}

func moderationActorID(metadata map[string]string) uuid.UUID {
	raw := strings.TrimSpace(metadata[MetadataUserID])
	if raw == "" {
		return uuid.Nil
	}
	actorID, err := uuid.Parse(raw)
	if err != nil {
		return uuid.Nil
	}
	return actorID
}

func (r *Repository) applyProjectResult(ctx context.Context, projectID uuid.UUID, field string, text string, moderatedAt time.Time) (*AppliedEvent, error) {
	switch field {
	case FieldProjectTitle:
		return projectModerationEvent(r.db.QueryRowContext(ctx, `
            UPDATE project
            SET title_moderated = $2,
                title_moderated_at = $3
            WHERE id = $1
            RETURNING id
        `, projectID, text, moderatedAt))
	case FieldProjectComment:
		return projectModerationEvent(r.db.QueryRowContext(ctx, `
            UPDATE project
            SET comment_moderated = $2,
                comment_moderated_at = $3
            WHERE id = $1
            RETURNING id
        `, projectID, text, moderatedAt))
	default:
		return nil, nil
	}
}

func (r *Repository) applyTaskResult(ctx context.Context, taskID uuid.UUID, field string, text string, moderatedAt time.Time) (*AppliedEvent, error) {
	switch field {
	case FieldTaskTitle:
		return taskModerationEvent(r.db.QueryRowContext(ctx, `
            UPDATE kanban_task
            SET title_moderated = $2,
                title_moderated_at = $3
            FROM kanban k
            WHERE kanban_task.id = $1
              AND k.id = kanban_task.kanban_id
            RETURNING kanban_task.id, kanban_task.kanban_id, k.project_id
        `, taskID, text, moderatedAt))
	case FieldTaskDesc:
		return taskModerationEvent(r.db.QueryRowContext(ctx, `
            UPDATE kanban_task
            SET description_moderated = $2,
                description_moderated_at = $3
            FROM kanban k
            WHERE kanban_task.id = $1
              AND k.id = kanban_task.kanban_id
            RETURNING kanban_task.id, kanban_task.kanban_id, k.project_id
        `, taskID, text, moderatedAt))
	case FieldTaskComment:
		return taskModerationEvent(r.db.QueryRowContext(ctx, `
            UPDATE kanban_task
            SET comment_moderated = $2,
                comment_moderated_at = $3
            FROM kanban k
            WHERE kanban_task.id = $1
              AND k.id = kanban_task.kanban_id
            RETURNING kanban_task.id, kanban_task.kanban_id, k.project_id
        `, taskID, text, moderatedAt))
	default:
		return nil, nil
	}
}

func (r *Repository) applyBoardResult(ctx context.Context, boardID uuid.UUID, field string, text string, moderatedAt time.Time) (*AppliedEvent, error) {
	switch field {
	case FieldBoardTitle:
		return boardModerationEvent(r.db.QueryRowContext(ctx, `
            UPDATE kanban
            SET title_moderated = $2,
                title_moderated_at = $3
            WHERE id = $1
            RETURNING id, project_id
        `, boardID, text, moderatedAt))
	case FieldBoardComment:
		return boardModerationEvent(r.db.QueryRowContext(ctx, `
            UPDATE kanban
            SET comment_moderated = $2,
                comment_moderated_at = $3
            WHERE id = $1
            RETURNING id, project_id
        `, boardID, text, moderatedAt))
	default:
		return nil, nil
	}
}

func (r *Repository) applyColumnResult(ctx context.Context, columnID uuid.UUID, field string, text string, moderatedAt time.Time) (*AppliedEvent, error) {
	switch field {
	case FieldColumnTitle:
		return columnModerationEvent(r.db.QueryRowContext(ctx, `
            UPDATE columns
            SET title_moderated = $2,
                title_moderated_at = $3
            FROM kanban k
            WHERE columns.id = $1
              AND k.id = columns.kanban_id
            RETURNING columns.id, columns.kanban_id, k.project_id
        `, columnID, text, moderatedAt))
	case FieldColumnComment:
		return columnModerationEvent(r.db.QueryRowContext(ctx, `
            UPDATE columns
            SET comment_moderated = $2,
                comment_moderated_at = $3
            FROM kanban k
            WHERE columns.id = $1
              AND k.id = columns.kanban_id
            RETURNING columns.id, columns.kanban_id, k.project_id
        `, columnID, text, moderatedAt))
	default:
		return nil, nil
	}
}

func projectModerationEvent(row *sql.Row) (*AppliedEvent, error) {
	var projectID uuid.UUID
	if err := row.Scan(&projectID); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, nil
		}
		return nil, err
	}
	return &AppliedEvent{
		EventType: "project.updated",
		ProjectID: projectID,
		EntityID:  projectID,
	}, nil
}

func boardModerationEvent(row *sql.Row) (*AppliedEvent, error) {
	var boardID uuid.UUID
	var projectID uuid.UUID
	if err := row.Scan(&boardID, &projectID); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, nil
		}
		return nil, err
	}
	return &AppliedEvent{
		EventType: "board.updated",
		ProjectID: projectID,
		BoardID:   boardID,
		EntityID:  boardID,
	}, nil
}

func columnModerationEvent(row *sql.Row) (*AppliedEvent, error) {
	var columnID uuid.UUID
	var boardID uuid.UUID
	var projectID uuid.UUID
	if err := row.Scan(&columnID, &boardID, &projectID); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, nil
		}
		return nil, err
	}
	return &AppliedEvent{
		EventType: "column.updated",
		ProjectID: projectID,
		BoardID:   boardID,
		EntityID:  columnID,
	}, nil
}

func taskModerationEvent(row *sql.Row) (*AppliedEvent, error) {
	var taskID uuid.UUID
	var boardID uuid.UUID
	var projectID uuid.UUID
	if err := row.Scan(&taskID, &boardID, &projectID); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, nil
		}
		return nil, err
	}
	return &AppliedEvent{
		EventType: "task.updated",
		ProjectID: projectID,
		BoardID:   boardID,
		EntityID:  taskID,
	}, nil
}
