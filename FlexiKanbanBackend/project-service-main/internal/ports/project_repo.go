package ports

import (
	"context"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
)

type ProjectRepository interface {
	Create(ctx context.Context, p *domain.Project) error
	Update(ctx context.Context, update *domain.ProjectUpdate) error
	Delete(ctx context.Context, id uuid.UUID, userID uuid.UUID) error
	GetByID(ctx context.Context, id uuid.UUID, userID uuid.UUID) (*domain.Project, error)
	GetByIDs(ctx context.Context, ids []uuid.UUID, userID uuid.UUID) ([]*domain.Project, error)
	ListByUser(ctx context.Context, userID uuid.UUID) ([]*domain.Project, error)
	CountByUser(ctx context.Context, userID uuid.UUID) (int, error)
	Reorder(ctx context.Context, userID uuid.UUID, orderedIDs []uuid.UUID) error

	CreateTemplate(ctx context.Context, template *domain.ProjectTemplate) error
	GetTemplateByID(ctx context.Context, id uuid.UUID, userID uuid.UUID) (*domain.ProjectTemplate, error)
	ListTemplates(ctx context.Context, userID uuid.UUID) ([]*domain.ProjectTemplate, error)
	DeleteTemplate(ctx context.Context, id uuid.UUID, userID uuid.UUID) error

	AddFile(ctx context.Context, f *domain.ProjectFile, userID uuid.UUID) error
	GetFileByID(ctx context.Context, fileID uuid.UUID, userID uuid.UUID) (*domain.ProjectFile, error)
	ListFiles(ctx context.Context, projectID uuid.UUID, userID uuid.UUID) ([]*domain.ProjectFile, error)
	CountFiles(ctx context.Context, projectID uuid.UUID, userID uuid.UUID) (int, error)
	DeleteFile(ctx context.Context, fileID uuid.UUID, userID uuid.UUID) error

	UpdateAvatar(ctx context.Context, projectID uuid.UUID, userID uuid.UUID, path string, fileType string, moderationHash *string, moderationPending bool) error
	ClearAvatar(ctx context.Context, projectID uuid.UUID, userID uuid.UUID) error
}
