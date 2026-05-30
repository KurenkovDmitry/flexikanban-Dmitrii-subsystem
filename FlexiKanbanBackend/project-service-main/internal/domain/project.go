package domain

import (
	"time"

	"github.com/google/uuid"
)

// Project - доменная сущность проекта
type Project struct {
	ID                      uuid.UUID              `json:"id"`
	UserID                  uuid.UUID              `json:"user_id"`
	Title                   string                 `json:"title"`
	CreatedAt               *time.Time             `json:"created_at,omitempty"`
	UpdatedAt               *time.Time             `json:"updated_at,omitempty"`
	TitleModerated          *string                `json:"-"`
	AvatarURL               *string                `json:"avatar_url,omitempty"`
	AvatarPath              *string                `json:"-"`
	AvatarFileType          *string                `json:"-"`
	AvatarNeedsBlur         bool                   `json:"avatar_needs_blur"`
	AvatarModerationPending bool                   `json:"avatar_moderation_pending"`
	AvatarModerationHash    *string                `json:"-"`
	Comment                 *string                `json:"comment,omitempty"`
	CommentModerated        *string                `json:"-"`
	IsDeleted               bool                   `json:"is_deleted"`
	BoardStyle              map[string]interface{} `json:"board_style,omitempty"`
	Status                  map[string]interface{} `json:"status,omitempty"`
	Favorite                *bool                  `json:"favorite,omitempty"`
	VisibleForRoles         []string               `json:"visible_for_roles,omitempty"`
	TaskReminderFrequency   *string                `json:"task_reminder_frequency,omitempty"`
	TaskReminderNextSend    *time.Time             `json:"task_reminder_next_send,omitempty"`
	Position                *int                   `json:"position,omitempty"`
	Files                   []*ProjectFile         `json:"files,omitempty"` // связь 1:N
	OverdueTasks            int                    `json:"overdue_tasks,omitempty"`
	OverdueTasksWithSub     int                    `json:"overdue_tasks_with_subprojects,omitempty"`
	DueSoonTasks            int                    `json:"due_soon_tasks,omitempty"`
	DueSoonTasksWithSub     int                    `json:"due_soon_tasks_with_subprojects,omitempty"`
}

// ProjectFile - сущность файла проекта
type ProjectFile struct {
	ID                uuid.UUID `json:"id"`
	ProjectID         uuid.UUID `json:"project_id"`
	FileURL           string    `json:"file_url"`
	FileType          string    `json:"file_type"`
	NeedsBlur         bool      `json:"needs_blur"`
	ModerationPending bool      `json:"moderation_pending"`
	ModerationHash    *string   `json:"-"`
	UploadedAt        time.Time `json:"uploaded_at"`
}

// ProjectTemplate represents a reusable project template.
type ProjectTemplate struct {
	ID          uuid.UUID              `json:"id"`
	AuthorID    uuid.UUID              `json:"author_id"`
	Name        string                 `json:"name"`
	WhoCanUse   []uuid.UUID            `json:"who_can_use,omitempty"`
	Description *string                `json:"description,omitempty"`
	Comment     *string                `json:"comment,omitempty"`
	Structure   map[string]interface{} `json:"structure,omitempty"`
	Status      map[string]interface{} `json:"status,omitempty"`
}

// ProjectUpdate represents mutable project fields.
type ProjectUpdate struct {
	ID                    uuid.UUID
	UserID                uuid.UUID
	Title                 *string
	Comment               *string
	BoardStyle            *map[string]interface{}
	Status                *map[string]interface{}
	Favorite              *bool
	VisibleForRoles       *[]string
	TaskReminderFrequency *string
	TaskReminderNextSend  *time.Time
}
