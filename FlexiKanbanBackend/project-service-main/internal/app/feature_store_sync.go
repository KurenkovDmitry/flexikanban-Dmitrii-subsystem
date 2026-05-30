package app

import (
	"context"

	"github.com/google/uuid"
	"project-service-main/internal/ports"
)

func syncProjectFeatures(ctx context.Context, store ports.ProjectFeatureStore, projectID uuid.UUID) {
	if store == nil || projectID == uuid.Nil {
		return
	}
	_ = store.RefreshProjectFeatures(ctx, projectID)
}
