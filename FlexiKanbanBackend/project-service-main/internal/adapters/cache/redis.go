package cache

import (
	"context"
	"encoding/json"
	"fmt"
	"time"

	"github.com/google/uuid"
	"github.com/redis/go-redis/v9"
	"project-service-main/internal/domain"
	"project-service-main/internal/ports"
)

const defaultProjectCacheTTL = 5 * time.Minute

type cachedProject struct {
	ID                    uuid.UUID              `json:"id"`
	UserID                uuid.UUID              `json:"user_id"`
	Title                 string                 `json:"title"`
	TitleModerated        *string                `json:"title_moderated,omitempty"`
	AvatarURL             *string                `json:"avatar_url,omitempty"`
	AvatarPath            *string                `json:"avatar_path,omitempty"`
	AvatarFileType        *string                `json:"avatar_file_type,omitempty"`
	Comment               *string                `json:"comment,omitempty"`
	CommentModerated      *string                `json:"comment_moderated,omitempty"`
	IsDeleted             bool                   `json:"is_deleted"`
	BoardStyle            map[string]interface{} `json:"board_style,omitempty"`
	Favorite              *bool                  `json:"favorite,omitempty"`
	VisibleForRoles       []string               `json:"visible_for_roles,omitempty"`
	TaskReminderFrequency *string                `json:"task_reminder_frequency,omitempty"`
	TaskReminderNextSend  *time.Time             `json:"task_reminder_next_send,omitempty"`
	Position              *int                   `json:"position,omitempty"`
	OverdueTasks          int                    `json:"overdue_tasks,omitempty"`
	OverdueTasksWithSub   int                    `json:"overdue_tasks_with_subprojects,omitempty"`
	DueSoonTasks          int                    `json:"due_soon_tasks,omitempty"`
	DueSoonTasksWithSub   int                    `json:"due_soon_tasks_with_subprojects,omitempty"`
}

func newCachedProject(project *domain.Project) *cachedProject {
	if project == nil {
		return nil
	}
	return &cachedProject{
		ID:                    project.ID,
		UserID:                project.UserID,
		Title:                 project.Title,
		TitleModerated:        project.TitleModerated,
		AvatarURL:             project.AvatarURL,
		AvatarPath:            project.AvatarPath,
		AvatarFileType:        project.AvatarFileType,
		Comment:               project.Comment,
		CommentModerated:      project.CommentModerated,
		IsDeleted:             project.IsDeleted,
		BoardStyle:            project.BoardStyle,
		Favorite:              project.Favorite,
		VisibleForRoles:       project.VisibleForRoles,
		TaskReminderFrequency: project.TaskReminderFrequency,
		TaskReminderNextSend:  project.TaskReminderNextSend,
		Position:              project.Position,
		OverdueTasks:          project.OverdueTasks,
		OverdueTasksWithSub:   project.OverdueTasksWithSub,
		DueSoonTasks:          project.DueSoonTasks,
		DueSoonTasksWithSub:   project.DueSoonTasksWithSub,
	}
}

func (p *cachedProject) toDomain() *domain.Project {
	if p == nil {
		return nil
	}
	return &domain.Project{
		ID:                    p.ID,
		UserID:                p.UserID,
		Title:                 p.Title,
		TitleModerated:        p.TitleModerated,
		AvatarURL:             p.AvatarURL,
		AvatarPath:            p.AvatarPath,
		AvatarFileType:        p.AvatarFileType,
		Comment:               p.Comment,
		CommentModerated:      p.CommentModerated,
		IsDeleted:             p.IsDeleted,
		BoardStyle:            p.BoardStyle,
		Favorite:              p.Favorite,
		VisibleForRoles:       p.VisibleForRoles,
		TaskReminderFrequency: p.TaskReminderFrequency,
		TaskReminderNextSend:  p.TaskReminderNextSend,
		Position:              p.Position,
		OverdueTasks:          p.OverdueTasks,
		OverdueTasksWithSub:   p.OverdueTasksWithSub,
		DueSoonTasks:          p.DueSoonTasks,
		DueSoonTasksWithSub:   p.DueSoonTasksWithSub,
	}
}

type ProjectRedisCache struct {
	client *redis.Client
	ttl    time.Duration
}

var _ ports.ProjectCache = (*ProjectRedisCache)(nil)

func NewProjectRedisCache(addr string, password string, db int, ttl time.Duration) *ProjectRedisCache {
	if ttl <= 0 {
		ttl = defaultProjectCacheTTL
	}
	return &ProjectRedisCache{
		client: redis.NewClient(&redis.Options{
			Addr:     addr,
			Password: password,
			DB:       db,
		}),
		ttl: ttl,
	}
}

func (c *ProjectRedisCache) Close() error {
	if c == nil || c.client == nil {
		return nil
	}
	return c.client.Close()
}

func (c *ProjectRedisCache) Ping(ctx context.Context) error {
	if c == nil || c.client == nil {
		return fmt.Errorf("redis cache is not initialized")
	}
	return c.client.Ping(ctx).Err()
}

func (c *ProjectRedisCache) GetMany(ctx context.Context, userID uuid.UUID, ids []uuid.UUID) (map[uuid.UUID]*domain.Project, error) {
	result := make(map[uuid.UUID]*domain.Project)
	if c == nil || c.client == nil || len(ids) == 0 {
		return result, nil
	}

	uniqIDs := dedupeUUIDs(ids)
	keys := make([]string, len(uniqIDs))
	for i, id := range uniqIDs {
		keys[i] = projectCacheKey(userID, id)
	}

	items, err := c.client.MGet(ctx, keys...).Result()
	if err != nil {
		return nil, err
	}

	toDelete := make([]string, 0)
	for i, raw := range items {
		if raw == nil {
			continue
		}
		payload, ok := raw.(string)
		if !ok {
			toDelete = append(toDelete, keys[i])
			continue
		}
		var cached cachedProject
		if err := json.Unmarshal([]byte(payload), &cached); err != nil {
			toDelete = append(toDelete, keys[i])
			continue
		}
		project := cached.toDomain()
		if project == nil {
			continue
		}
		result[project.ID] = project
	}
	if len(toDelete) > 0 {
		_ = c.client.Del(ctx, toDelete...).Err()
	}
	return result, nil
}

func (c *ProjectRedisCache) SetMany(ctx context.Context, userID uuid.UUID, projects []*domain.Project) error {
	if c == nil || c.client == nil || len(projects) == 0 {
		return nil
	}

	pipe := c.client.Pipeline()
	for _, project := range projects {
		if project == nil || project.ID == uuid.Nil {
			continue
		}
		cached := newCachedProject(project)
		if cached == nil {
			continue
		}
		payload, err := json.Marshal(cached)
		if err != nil {
			continue
		}
		pipe.Set(ctx, projectCacheKey(userID, project.ID), payload, c.ttl)
	}
	_, err := pipe.Exec(ctx)
	return err
}

func (c *ProjectRedisCache) Invalidate(ctx context.Context, userID uuid.UUID, ids []uuid.UUID) error {
	if c == nil || c.client == nil || len(ids) == 0 {
		return nil
	}
	uniqIDs := dedupeUUIDs(ids)
	keys := make([]string, 0, len(uniqIDs))
	for _, id := range uniqIDs {
		if id == uuid.Nil {
			continue
		}
		keys = append(keys, projectCacheKey(userID, id))
	}
	if len(keys) == 0 {
		return nil
	}
	return c.client.Del(ctx, keys...).Err()
}

func projectCacheKey(userID uuid.UUID, projectID uuid.UUID) string {
	return fmt.Sprintf("project-service:project:%s:%s", userID.String(), projectID.String())
}

func dedupeUUIDs(ids []uuid.UUID) []uuid.UUID {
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
