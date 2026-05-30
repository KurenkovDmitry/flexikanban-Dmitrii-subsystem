package app

import (
	"context"

	"project-service-main/internal/domain"
	"project-service-main/internal/ports"
)

type NotificationUseCase struct {
	repo ports.NotificationRepository
}

func NewNotificationUseCase(repo ports.NotificationRepository) *NotificationUseCase {
	return &NotificationUseCase{repo: repo}
}

func (uc *NotificationUseCase) ListCandidates(ctx context.Context, windowHours int, pastHours int) ([]*domain.NotificationCandidate, error) {
	if uc == nil || uc.repo == nil {
		return nil, domain.ErrInternal
	}
	if windowHours <= 0 {
		windowHours = 24
	}
	if pastHours < 0 {
		pastHours = 0
	}
	return uc.repo.ListCandidates(ctx, windowHours, pastHours)
}

func (uc *NotificationUseCase) StreamCandidates(
	ctx context.Context,
	windowHours int,
	pastHours int,
	batchSize int,
	yield func([]*domain.NotificationCandidate) error,
) error {
	if uc == nil || uc.repo == nil || yield == nil {
		return domain.ErrInternal
	}
	if windowHours <= 0 {
		windowHours = 24
	}
	if pastHours < 0 {
		pastHours = 0
	}
	if batchSize <= 0 {
		batchSize = 500
	}
	return uc.repo.StreamCandidates(ctx, windowHours, pastHours, batchSize, yield)
}
