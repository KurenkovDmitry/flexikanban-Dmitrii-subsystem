package app

import (
	"context"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
	"project-service-main/internal/ports"
)

// AccessUseCase wraps access checks.
type AccessUseCase struct {
	repo ports.AccessRepository
}

// NewAccessUseCase constructs access usecase.
func NewAccessUseCase(repo ports.AccessRepository) *AccessUseCase {
	return &AccessUseCase{repo: repo}
}

// EnsureProjectAccess verifies project access for the user.
func (uc *AccessUseCase) EnsureProjectAccess(ctx context.Context, projectID, userID uuid.UUID) error {
	if projectID == uuid.Nil || userID == uuid.Nil {
		return domain.ErrInvalidInput
	}
	ok, err := uc.repo.HasProjectAccess(ctx, projectID, userID)
	if err != nil {
		return err
	}
	if !ok {
		return domain.ErrNotFound
	}
	return nil
}

// EnsureBoardAccess verifies board access for the user.
func (uc *AccessUseCase) EnsureBoardAccess(ctx context.Context, projectID, boardID, userID uuid.UUID) error {
	if projectID == uuid.Nil || boardID == uuid.Nil || userID == uuid.Nil {
		return domain.ErrInvalidInput
	}
	ok, err := uc.repo.HasBoardAccess(ctx, projectID, boardID, userID)
	if err != nil {
		return err
	}
	if !ok {
		return domain.ErrNotFound
	}
	return nil
}

// EnsureTaskAccess verifies task access for the user.
func (uc *AccessUseCase) EnsureTaskAccess(ctx context.Context, projectID, boardID, taskID, userID uuid.UUID) error {
	if projectID == uuid.Nil || boardID == uuid.Nil || taskID == uuid.Nil || userID == uuid.Nil {
		return domain.ErrInvalidInput
	}
	ok, err := uc.repo.HasTaskAccess(ctx, projectID, boardID, taskID, userID)
	if err != nil {
		return err
	}
	if !ok {
		return domain.ErrNotFound
	}
	return nil
}
