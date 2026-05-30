package app

import (
	"context"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
	"project-service-main/internal/ports"
)

func attachSharedProjects(
	ctx context.Context,
	users ports.UserDirectoryRepository,
	viewerID uuid.UUID,
	participant *domain.UserChatParticipant,
) error {
	if users == nil || participant == nil {
		return domain.ErrInternal
	}
	if viewerID == uuid.Nil || participant.UserID == uuid.Nil || viewerID == participant.UserID {
		return nil
	}

	sharedProjects, err := users.ListSharedProjects(ctx, viewerID, participant.UserID)
	if err != nil {
		return err
	}
	participant.SharedProjects = sharedProjects
	return nil
}
