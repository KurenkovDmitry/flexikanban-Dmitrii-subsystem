package ports

import (
	"context"

	"project-service-main/internal/domain"
)

// NotificationRepository provides reminder candidates for downstream notification workers.
type NotificationRepository interface {
	ListCandidates(ctx context.Context, windowHours int, pastHours int) ([]*domain.NotificationCandidate, error)
	StreamCandidates(ctx context.Context, windowHours int, pastHours int, batchSize int, yield func([]*domain.NotificationCandidate) error) error
}
