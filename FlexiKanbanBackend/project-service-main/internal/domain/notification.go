package domain

import (
	"time"

	"github.com/google/uuid"
)

// NotificationCandidate describes a single user-task reminder candidate.
type NotificationCandidate struct {
	UserID              uuid.UUID  `json:"user_id"`
	Email               string     `json:"email"`
	ProjectID           uuid.UUID  `json:"project_id"`
	ProjectTitle        string     `json:"project_title"`
	ProjectNotifyBefore *string    `json:"project_notify_before,omitempty"`
	BoardID             uuid.UUID  `json:"board_id"`
	BoardTitle          string     `json:"board_title"`
	BoardNotifyBefore   *string    `json:"board_notify_before,omitempty"`
	ColumnID            *uuid.UUID `json:"column_id,omitempty"`
	ColumnTitle         *string    `json:"column_title,omitempty"`
	ColumnNotifyBefore  *string    `json:"column_notify_before,omitempty"`
	TaskID              uuid.UUID  `json:"task_id"`
	TaskTitle           string     `json:"task_title"`
	TaskNotifyBefore    *string    `json:"task_notify_before,omitempty"`
	DueAt               time.Time  `json:"due_at"`
}
