package ports

import (
	"context"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
)

type ProjectCache interface {
	GetMany(ctx context.Context, userID uuid.UUID, ids []uuid.UUID) (map[uuid.UUID]*domain.Project, error)
	SetMany(ctx context.Context, userID uuid.UUID, projects []*domain.Project) error
	Invalidate(ctx context.Context, userID uuid.UUID, ids []uuid.UUID) error
}
