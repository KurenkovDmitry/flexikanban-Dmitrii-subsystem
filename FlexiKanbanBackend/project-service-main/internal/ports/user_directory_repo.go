package ports

import (
	"context"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
)

// UserDirectoryRepository provides project-scoped and site-wide user directory lookups.
type UserDirectoryRepository interface {
	GetByID(ctx context.Context, userID uuid.UUID) (*domain.UserDirectoryEntry, error)
	SearchUsers(ctx context.Context, query string, limit int) ([]domain.UserDirectoryEntry, error)
	ListProjectParticipants(ctx context.Context, projectID uuid.UUID) ([]domain.UserDirectoryEntry, error)
	GetProjectParticipant(ctx context.Context, projectID, userID uuid.UUID) (*domain.UserDirectoryEntry, error)
	ListSharedProjects(ctx context.Context, viewerID, userID uuid.UUID) ([]domain.SharedProjectSummary, error)
}
