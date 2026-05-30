package app

import (
	"context"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
	"project-service-main/internal/ports"
)

func loadProjectByID(
	ctx context.Context,
	repo ports.ProjectRepository,
	cache ports.ProjectCache,
	id uuid.UUID,
	userID uuid.UUID,
) (*domain.Project, error) {
	projects, err := loadProjectsByIDs(ctx, repo, cache, []uuid.UUID{id}, userID)
	if err != nil {
		return nil, err
	}
	project, ok := projects[id]
	if !ok || project == nil {
		return nil, domain.ErrNotFound
	}
	return project, nil
}

func loadProjectsByIDs(
	ctx context.Context,
	repo ports.ProjectRepository,
	cache ports.ProjectCache,
	ids []uuid.UUID,
	userID uuid.UUID,
) (map[uuid.UUID]*domain.Project, error) {
	result := make(map[uuid.UUID]*domain.Project)
	uniqIDs := dedupeProjectIDs(ids)
	if len(uniqIDs) == 0 {
		return result, nil
	}

	missing := uniqIDs
	if cache != nil {
		cached, err := cache.GetMany(ctx, userID, uniqIDs)
		if err == nil {
			missing = make([]uuid.UUID, 0, len(uniqIDs))
			for _, id := range uniqIDs {
				project, ok := cached[id]
				if !ok || project == nil {
					missing = append(missing, id)
					continue
				}
				result[id] = project
			}
		}
	}

	if len(missing) > 0 {
		loaded, err := repo.GetByIDs(ctx, missing, userID)
		if err != nil {
			return nil, err
		}
		if len(loaded) > 0 {
			for _, project := range loaded {
				if project == nil {
					continue
				}
				result[project.ID] = project
			}
			if cache != nil {
				_ = cache.SetMany(ctx, userID, loaded)
			}
		}
	}

	return result, nil
}

func dedupeProjectIDs(ids []uuid.UUID) []uuid.UUID {
	if len(ids) == 0 {
		return nil
	}
	out := make([]uuid.UUID, 0, len(ids))
	seen := make(map[uuid.UUID]struct{}, len(ids))
	for _, id := range ids {
		if id == uuid.Nil {
			continue
		}
		if _, ok := seen[id]; ok {
			continue
		}
		seen[id] = struct{}{}
		out = append(out, id)
	}
	return out
}
