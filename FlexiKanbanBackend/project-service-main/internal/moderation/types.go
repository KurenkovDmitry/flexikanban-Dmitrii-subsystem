package moderation

import "time"

const (
	EntityTypeProject     = "project"
	EntityTypeTask        = "task"
	EntityTypeBoard       = "board"
	EntityTypeColumn      = "column"
	EntityTypeProjectFile = "project_file"
	EntityTypeBoardFile   = "board_file"
	EntityTypeTaskFile    = "task_file"

	MetadataUserID = "user_id"

	FieldProjectTitle   = "title"
	FieldProjectComment = "comment"
	FieldProjectAvatar  = "avatar"
	FieldProjectFile    = "file"
	FieldTaskTitle      = "title"
	FieldTaskDesc       = "description"
	FieldTaskComment    = "comment"
	FieldTaskFile       = "file"
	FieldBoardTitle     = "title"
	FieldBoardComment   = "comment"
	FieldBoardFile      = "file"
	FieldColumnTitle    = "title"
	FieldColumnComment  = "comment"

	StatusReady = "ready"

	PayloadTypeText  = "text"
	PayloadTypeImage = "image"
)

type Job struct {
	EventID       string            `json:"event_id"`
	SourceService string            `json:"source_service"`
	EntityType    string            `json:"entity_type"`
	EntityID      string            `json:"entity_id"`
	FieldName     string            `json:"field_name"`
	PayloadType   string            `json:"payload_type,omitempty"`
	Text          string            `json:"text,omitempty"`
	ImageHash     string            `json:"image_hash,omitempty"`
	Cause         string            `json:"cause,omitempty"`
	Metadata      map[string]string `json:"metadata,omitempty"`
	RequestedAt   time.Time         `json:"requested_at"`
}

type Result struct {
	EventID       string            `json:"event_id"`
	SourceService string            `json:"source_service"`
	EntityType    string            `json:"entity_type"`
	EntityID      string            `json:"entity_id"`
	FieldName     string            `json:"field_name"`
	PayloadType   string            `json:"payload_type,omitempty"`
	OriginalText  string            `json:"original_text,omitempty"`
	ModeratedText string            `json:"moderated_text,omitempty"`
	Clean         bool              `json:"clean"`
	Warnings      []string          `json:"warnings,omitempty"`
	ImageHash     string            `json:"image_hash,omitempty"`
	ImageStatus   string            `json:"image_status,omitempty"`
	NeedsBlur     bool              `json:"needs_blur,omitempty"`
	Status        string            `json:"status"`
	Error         string            `json:"error,omitempty"`
	Cause         string            `json:"cause,omitempty"`
	Metadata      map[string]string `json:"metadata,omitempty"`
	ModeratedAt   time.Time         `json:"moderated_at"`
}
