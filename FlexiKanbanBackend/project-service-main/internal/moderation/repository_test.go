package moderation

import (
	"testing"

	"github.com/google/uuid"
)

func TestModerationActorIDReadsMetadataUserID(t *testing.T) {
	t.Parallel()

	userID := uuid.New()

	got := moderationActorID(map[string]string{MetadataUserID: userID.String()})

	if got != userID {
		t.Fatalf("expected actor_id=%s actual=%s", userID, got)
	}
}

func TestModerationActorIDIgnoresInvalidMetadataUserID(t *testing.T) {
	t.Parallel()

	got := moderationActorID(map[string]string{MetadataUserID: "not-a-uuid"})

	if got != uuid.Nil {
		t.Fatalf("expected empty actor_id for invalid metadata actual=%s", got)
	}
}
