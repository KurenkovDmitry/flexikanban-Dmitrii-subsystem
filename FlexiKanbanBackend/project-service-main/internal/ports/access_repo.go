package ports

import (
	"context"

	"github.com/google/uuid"
)

// AccessRepository provides access checks without loading full entities.
type AccessRepository interface {
	HasProjectAccess(ctx context.Context, projectID, userID uuid.UUID) (bool, error)
	HasBoardAccess(ctx context.Context, projectID, boardID, userID uuid.UUID) (bool, error)
	HasTaskAccess(ctx context.Context, projectID, boardID, taskID, userID uuid.UUID) (bool, error)
}
