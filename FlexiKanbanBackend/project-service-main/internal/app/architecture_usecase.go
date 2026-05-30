package app

import (
	"context"
	"strings"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
	"project-service-main/internal/ports"
)

const (
	maxArchitectureTitleLen   = 120
	maxArchitectureDescLen    = 2000
	maxArchitectureSourceLen  = 64
	maxArchitectureExcerptLen = 4000
	maxArchitectureCommentLen = 2000
)

type ArchitectureUseCase struct {
	repo         ports.ArchitectureRepository
	featureStore ports.ProjectFeatureStore
}

type CreateArchitectureLayerInput struct {
	UserID      uuid.UUID
	Title       string
	Description *string
	Source      *string
	Position    *int
}

type UpdateArchitectureLayerInput struct {
	UserID      uuid.UUID
	LayerID     uuid.UUID
	Title       *string
	Description *string
	Source      *string
	Position    *int
}

type ListArchitectureEntriesInput struct {
	ProjectID  uuid.UUID
	UserID     uuid.UUID
	TaskID     *uuid.UUID
	LayerID    *uuid.UUID
	SourceType *string
}

type CreateTaskArchitectureEntryInput struct {
	ProjectID  uuid.UUID
	BoardID    uuid.UUID
	TaskID     uuid.UUID
	UserID     uuid.UUID
	LayerID    uuid.UUID
	SourceType *string
	Excerpt    string
	Comment    *string
}

type UpdateArchitectureEntryInput struct {
	ProjectID uuid.UUID
	UserID    uuid.UUID
	EntryID   uuid.UUID
	LayerID   *uuid.UUID
	Excerpt   *string
	Comment   *string
}

func NewArchitectureUseCase(repo ports.ArchitectureRepository) *ArchitectureUseCase {
	return &ArchitectureUseCase{repo: repo}
}

func (uc *ArchitectureUseCase) SetFeatureStore(store ports.ProjectFeatureStore) {
	if uc == nil {
		return
	}
	uc.featureStore = store
}

func (uc *ArchitectureUseCase) ListLayers(ctx context.Context, userID uuid.UUID) ([]*domain.ArchitectureLayer, error) {
	if userID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}
	return uc.repo.ListLayers(ctx)
}

func (uc *ArchitectureUseCase) CreateLayer(ctx context.Context, input CreateArchitectureLayerInput) (*domain.ArchitectureLayer, error) {
	if input.UserID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}
	title, err := validateRequiredText(input.Title, maxArchitectureTitleLen)
	if err != nil {
		return nil, err
	}
	description, err := validateOptionalText(input.Description, maxArchitectureDescLen)
	if err != nil {
		return nil, err
	}
	source, err := validateArchitectureSource(input.Source)
	if err != nil {
		return nil, err
	}

	layer := &domain.ArchitectureLayer{
		ID:          uuid.New(),
		Title:       title,
		Description: description,
		Source:      source,
		Position:    input.Position,
	}
	if err := uc.repo.CreateLayer(ctx, layer); err != nil {
		return nil, err
	}
	return uc.repo.GetLayerByID(ctx, layer.ID)
}

func (uc *ArchitectureUseCase) UpdateLayer(ctx context.Context, input UpdateArchitectureLayerInput) (*domain.ArchitectureLayer, error) {
	if input.UserID == uuid.Nil || input.LayerID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}
	if input.Title == nil && input.Description == nil && input.Source == nil && input.Position == nil {
		return nil, domain.ErrInvalidInput
	}

	var title *string
	if input.Title != nil {
		validated, err := validateRequiredText(*input.Title, maxArchitectureTitleLen)
		if err != nil {
			return nil, err
		}
		title = &validated
	}
	description, err := validateOptionalText(input.Description, maxArchitectureDescLen)
	if err != nil {
		return nil, err
	}
	source, err := validateArchitectureOptionalSource(input.Source)
	if err != nil {
		return nil, err
	}

	if err := uc.repo.UpdateLayer(ctx, &domain.ArchitectureLayerUpdate{
		ID:          input.LayerID,
		Title:       title,
		Description: description,
		Source:      source,
		Position:    input.Position,
	}); err != nil {
		return nil, err
	}
	return uc.repo.GetLayerByID(ctx, input.LayerID)
}

func (uc *ArchitectureUseCase) DeleteLayer(ctx context.Context, userID uuid.UUID, layerID uuid.UUID) error {
	if userID == uuid.Nil || layerID == uuid.Nil {
		return domain.ErrInvalidInput
	}
	return uc.repo.DeleteLayer(ctx, layerID)
}

func (uc *ArchitectureUseCase) ListProjectEntries(ctx context.Context, input ListArchitectureEntriesInput) ([]*domain.ArchitectureEntry, error) {
	if input.ProjectID == uuid.Nil || input.UserID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}
	sourceType, err := validateArchitectureOptionalSourceType(input.SourceType)
	if err != nil {
		return nil, err
	}
	return uc.repo.ListProjectEntries(ctx, input.ProjectID, input.UserID, input.TaskID, input.LayerID, sourceType)
}

func (uc *ArchitectureUseCase) CreateTaskEntry(ctx context.Context, input CreateTaskArchitectureEntryInput) (*domain.ArchitectureEntry, error) {
	if input.ProjectID == uuid.Nil || input.BoardID == uuid.Nil || input.TaskID == uuid.Nil || input.UserID == uuid.Nil || input.LayerID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}
	sourceType, err := validateArchitectureSourceType(input.SourceType)
	if err != nil {
		return nil, err
	}
	excerpt, err := validateRequiredText(input.Excerpt, maxArchitectureExcerptLen)
	if err != nil {
		return nil, err
	}
	comment, err := validateOptionalText(input.Comment, maxArchitectureCommentLen)
	if err != nil {
		return nil, err
	}

	entry := &domain.ArchitectureEntry{
		ID:         uuid.New(),
		LayerID:    input.LayerID,
		SourceType: sourceType,
		SourceID:   input.TaskID,
		Excerpt:    excerpt,
		Comment:    comment,
	}
	if err := uc.repo.CreateTaskEntry(ctx, entry, input.ProjectID, input.BoardID, input.TaskID, input.UserID); err != nil {
		return nil, err
	}
	syncProjectFeatures(ctx, uc.featureStore, input.ProjectID)
	return uc.repo.GetProjectEntryByID(ctx, input.ProjectID, input.UserID, entry.ID)
}

func (uc *ArchitectureUseCase) UpdateEntry(ctx context.Context, input UpdateArchitectureEntryInput) (*domain.ArchitectureEntry, error) {
	if input.ProjectID == uuid.Nil || input.UserID == uuid.Nil || input.EntryID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}
	if input.LayerID == nil && input.Excerpt == nil && input.Comment == nil {
		return nil, domain.ErrInvalidInput
	}

	var excerpt *string
	if input.Excerpt != nil {
		validated, err := validateRequiredText(*input.Excerpt, maxArchitectureExcerptLen)
		if err != nil {
			return nil, err
		}
		excerpt = &validated
	}
	comment, err := validateOptionalText(input.Comment, maxArchitectureCommentLen)
	if err != nil {
		return nil, err
	}

	if err := uc.repo.UpdateProjectEntry(ctx, &domain.ArchitectureEntryUpdate{
		ID:      input.EntryID,
		LayerID: input.LayerID,
		Excerpt: excerpt,
		Comment: comment,
	}, input.ProjectID, input.UserID); err != nil {
		return nil, err
	}
	syncProjectFeatures(ctx, uc.featureStore, input.ProjectID)
	return uc.repo.GetProjectEntryByID(ctx, input.ProjectID, input.UserID, input.EntryID)
}

func (uc *ArchitectureUseCase) DeleteEntry(ctx context.Context, projectID uuid.UUID, userID uuid.UUID, entryID uuid.UUID) error {
	if projectID == uuid.Nil || userID == uuid.Nil || entryID == uuid.Nil {
		return domain.ErrInvalidInput
	}
	if err := uc.repo.DeleteProjectEntry(ctx, projectID, userID, entryID); err != nil {
		return err
	}
	syncProjectFeatures(ctx, uc.featureStore, projectID)
	return nil
}

func validateArchitectureSource(source *string) (string, error) {
	if source == nil || strings.TrimSpace(*source) == "" {
		return domain.ArchitectureSourceCustom, nil
	}
	validated, err := validateRequiredText(*source, maxArchitectureSourceLen)
	if err != nil {
		return "", err
	}
	return strings.ToLower(validated), nil
}

func validateArchitectureOptionalSource(source *string) (*string, error) {
	if source == nil {
		return nil, nil
	}
	validated, err := validateArchitectureSource(source)
	if err != nil {
		return nil, err
	}
	return &validated, nil
}

func validateArchitectureSourceType(sourceType *string) (string, error) {
	if sourceType == nil || strings.TrimSpace(*sourceType) == "" {
		return domain.ArchitectureSourceTypeTaskDesc, nil
	}
	trimmed := strings.ToLower(strings.TrimSpace(*sourceType))
	switch trimmed {
	case domain.ArchitectureSourceTypeTaskDesc, domain.ArchitectureSourceTypeTaskComment:
		return trimmed, nil
	default:
		return "", domain.ErrInvalidInput
	}
}

func validateArchitectureOptionalSourceType(sourceType *string) (string, error) {
	if sourceType == nil || strings.TrimSpace(*sourceType) == "" {
		return "", nil
	}
	return validateArchitectureSourceType(sourceType)
}
