package domain

import "time"

const (
	ModerationStatusReady = "ready"
	ModerationStatusError = "error"

	ModerationPayloadText  = "text"
	ModerationPayloadImage = "image"
)

// ModerationJob is a text moderation request received from Kafka.
type ModerationJob struct {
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

// ModerationResultEvent is a text moderation result sent back via Kafka.
type ModerationResultEvent struct {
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

// ModerationState stores latest raw/moderated text for EOD rechecks.
type ModerationState struct {
	SourceService string
	EntityType    string
	EntityID      string
	FieldName     string
	PayloadType   string
	RawText       string
	ModeratedText string
	Clean         bool
	Warnings      []string
	ImageHash     string
	ImageStatus   string
	NeedsBlur     bool
	Metadata      map[string]string
	LexiconVer    int64
	UpdatedAt     time.Time
}
