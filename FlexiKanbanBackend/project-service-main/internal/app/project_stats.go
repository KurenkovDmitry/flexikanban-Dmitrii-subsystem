package app

import (
	"context"
	"encoding/json"
	"strconv"
	"strings"
	"time"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
)

type projectTaskStats struct {
	overdue     int
	overdueWith int
	dueSoon     int
	dueSoonWith int
}

type projectStatsCache struct {
	stats      map[uuid.UUID]projectTaskStats
	visiting   map[uuid.UUID]struct{}
	projects   map[uuid.UUID]*domain.Project
	completion *completionCache
	now        time.Time
}

func (uc *ProjectUseCase) populateProjectsStats(ctx context.Context, projects []*domain.Project, userID uuid.UUID) error {
	if uc.boardRepo == nil || uc.columnRepo == nil || uc.taskRepo == nil {
		return nil
	}
	cache := &projectStatsCache{
		stats:      make(map[uuid.UUID]projectTaskStats),
		visiting:   make(map[uuid.UUID]struct{}),
		projects:   make(map[uuid.UUID]*domain.Project),
		completion: newCompletionCache(),
		now:        time.Now().UTC(),
	}
	for _, project := range projects {
		if project != nil {
			cache.projects[project.ID] = project
		}
	}
	for _, project := range projects {
		if project == nil {
			continue
		}
		stats, err := uc.computeProjectStats(ctx, project, userID, cache)
		if err != nil {
			return err
		}
		assignProjectStats(project, stats)
	}
	return nil
}

func (uc *ProjectUseCase) populateProjectStats(ctx context.Context, project *domain.Project, userID uuid.UUID) error {
	if project == nil {
		return nil
	}
	if uc.boardRepo == nil || uc.columnRepo == nil || uc.taskRepo == nil {
		return nil
	}
	cache := &projectStatsCache{
		stats:      make(map[uuid.UUID]projectTaskStats),
		visiting:   make(map[uuid.UUID]struct{}),
		projects:   map[uuid.UUID]*domain.Project{project.ID: project},
		completion: newCompletionCache(),
		now:        time.Now().UTC(),
	}
	stats, err := uc.computeProjectStats(ctx, project, userID, cache)
	if err != nil {
		return err
	}
	assignProjectStats(project, stats)
	return nil
}

func assignProjectStats(project *domain.Project, stats projectTaskStats) {
	project.OverdueTasks = stats.overdue
	project.OverdueTasksWithSub = stats.overdueWith
	project.DueSoonTasks = stats.dueSoon
	project.DueSoonTasksWithSub = stats.dueSoonWith
}

func (uc *ProjectUseCase) computeProjectStats(ctx context.Context, project *domain.Project, userID uuid.UUID, cache *projectStatsCache) (projectTaskStats, error) {
	if project == nil {
		return projectTaskStats{}, nil
	}
	if cache == nil {
		cache = &projectStatsCache{
			stats:      make(map[uuid.UUID]projectTaskStats),
			visiting:   make(map[uuid.UUID]struct{}),
			projects:   make(map[uuid.UUID]*domain.Project),
			completion: newCompletionCache(),
			now:        time.Now().UTC(),
		}
	}
	if val, ok := cache.stats[project.ID]; ok {
		return val, nil
	}
	if _, ok := cache.visiting[project.ID]; ok {
		return projectTaskStats{}, nil
	}
	cache.visiting[project.ID] = struct{}{}

	directOverdue, directDueSoon, subProjectIDs, err := uc.computeProjectDirectStats(ctx, project, userID, cache)
	if err != nil {
		return projectTaskStats{}, err
	}

	missingSubprojectIDs := make([]uuid.UUID, 0, len(subProjectIDs))
	for subID := range subProjectIDs {
		if _, ok := cache.projects[subID]; ok {
			continue
		}
		missingSubprojectIDs = append(missingSubprojectIDs, subID)
	}
	if len(missingSubprojectIDs) > 0 {
		loaded, err := loadProjectsByIDs(ctx, uc.repo, uc.projectCache, missingSubprojectIDs, userID)
		if err != nil {
			return projectTaskStats{}, err
		}
		for _, subID := range missingSubprojectIDs {
			subProject, ok := loaded[subID]
			if !ok || subProject == nil {
				continue
			}
			cache.projects[subID] = subProject
		}
	}

	overdueWith := directOverdue
	dueSoonWith := directDueSoon
	for subID := range subProjectIDs {
		subProject, ok := cache.projects[subID]
		if !ok || subProject == nil {
			continue
		}
		subStats, err := uc.computeProjectStats(ctx, subProject, userID, cache)
		if err != nil {
			return projectTaskStats{}, err
		}
		overdueWith += subStats.overdueWith
		dueSoonWith += subStats.dueSoonWith
	}

	stats := projectTaskStats{
		overdue:     directOverdue,
		overdueWith: overdueWith,
		dueSoon:     directDueSoon,
		dueSoonWith: dueSoonWith,
	}
	cache.stats[project.ID] = stats
	delete(cache.visiting, project.ID)
	return stats, nil
}

func (uc *ProjectUseCase) computeProjectDirectStats(ctx context.Context, project *domain.Project, userID uuid.UUID, cache *projectStatsCache) (int, int, map[uuid.UUID]struct{}, error) {
	if project == nil {
		return 0, 0, nil, nil
	}
	boards, err := uc.boardRepo.ListBoardsByProject(ctx, project.ID, userID)
	if err != nil {
		return 0, 0, nil, err
	}
	defaultNotify := parseProjectNotifyDuration(project.TaskReminderFrequency)
	subProjects := make(map[uuid.UUID]struct{})
	overdue := 0
	dueSoon := 0

	for _, board := range boards {
		boardNotify := resolveNotifyBefore(board.Status, defaultNotify)
		columns, err := uc.columnRepo.ListColumnsByBoard(ctx, board.ID, project.ID, userID, defaultColumnGroupKey)
		if err != nil {
			return 0, 0, nil, err
		}
		columnNotify := make(map[uuid.UUID]time.Duration, len(columns))
		for _, column := range columns {
			columnNotify[column.ID] = resolveNotifyBefore(column.Status, defaultNotify)
		}

		tasks, err := uc.taskRepo.ListTasksByBoard(ctx, board.ID, project.ID, userID)
		if err != nil {
			return 0, 0, nil, err
		}
		for _, task := range tasks {
			if task == nil {
				continue
			}
			hydrateTaskDerivedFields(task)
			if task.SubProjectID != nil {
				subProjects[*task.SubProjectID] = struct{}{}
			}
			done, err := uc.isTaskDoneConsideringSubprojects(ctx, task, userID, cache.completion)
			if err != nil {
				return 0, 0, nil, err
			}
			if done {
				continue
			}
			if task.EndDate == nil {
				continue
			}

			notifyBefore := boardNotify
			if task.ColumnID != nil {
				if val, ok := columnNotify[*task.ColumnID]; ok {
					notifyBefore = val
				} else {
					notifyBefore = defaultNotify
				}
			}
			if val, ok := parseNotifyFromStatus(task.Status); ok {
				notifyBefore = val
			}
			if notifyBefore < 0 {
				notifyBefore = 0
			}

			if task.EndDate.Before(cache.now) {
				overdue++
				continue
			}
			if notifyBefore > 0 && !task.EndDate.After(cache.now.Add(notifyBefore)) {
				dueSoon++
			}
		}
	}

	return overdue, dueSoon, subProjects, nil
}

func (uc *ProjectUseCase) isTaskDoneConsideringSubprojects(ctx context.Context, task *domain.Task, userID uuid.UUID, cache *completionCache) (bool, error) {
	if task == nil {
		return false, nil
	}
	if isTaskDone(task) {
		return true, nil
	}
	if task.SubProjectID == nil {
		return false, nil
	}
	return uc.isProjectCompleted(ctx, *task.SubProjectID, userID, cache)
}

func (uc *ProjectUseCase) isProjectCompleted(ctx context.Context, projectID uuid.UUID, userID uuid.UUID, cache *completionCache) (bool, error) {
	if cache == nil {
		cache = newCompletionCache()
	}
	if val, ok := cache.completed[projectID]; ok {
		return val, nil
	}
	if _, ok := cache.visiting[projectID]; ok {
		return false, nil
	}
	cache.visiting[projectID] = struct{}{}
	boards, err := uc.boardRepo.ListBoardsByProject(ctx, projectID, userID)
	if err != nil {
		if isInaccessibleProjectScopeError(err) {
			cache.completed[projectID] = false
			delete(cache.visiting, projectID)
			return false, nil
		}
		return false, err
	}
	hasTasks := false
	for _, board := range boards {
		tasks, err := uc.taskRepo.ListTasksByBoard(ctx, board.ID, projectID, userID)
		if err != nil {
			if isInaccessibleProjectScopeError(err) {
				continue
			}
			return false, err
		}
		for _, task := range tasks {
			if task == nil {
				continue
			}
			hydrateTaskDerivedFields(task)
			done, err := uc.isTaskDoneConsideringSubprojects(ctx, task, userID, cache)
			if err != nil {
				return false, err
			}
			if !done {
				cache.completed[projectID] = false
				delete(cache.visiting, projectID)
				return false, nil
			}
			hasTasks = true
		}
	}
	if !hasTasks {
		cache.completed[projectID] = false
	} else {
		cache.completed[projectID] = true
	}
	delete(cache.visiting, projectID)
	return cache.completed[projectID], nil
}

func parseProjectNotifyDuration(raw *string) time.Duration {
	if raw == nil {
		return 0
	}
	value := strings.TrimSpace(*raw)
	if value == "" {
		return 0
	}
	if parsed, ok := parseNotifyDuration(value); ok {
		return parsed
	}
	return 0
}

func resolveNotifyBefore(status map[string]interface{}, fallback time.Duration) time.Duration {
	if val, ok := parseNotifyFromStatus(status); ok {
		return val
	}
	return fallback
}

func parseNotifyFromStatus(status map[string]interface{}) (time.Duration, bool) {
	if status == nil {
		return 0, false
	}
	if raw, ok := status["notify_before"]; ok {
		return parseNotifyValue(raw)
	}
	if raw, ok := status["notify_before_minutes"]; ok {
		return parseNotifyValue(raw)
	}
	return 0, false
}

func parseNotifyDuration(value string) (time.Duration, bool) {
	switch strings.ToLower(strings.TrimSpace(value)) {
	case "":
		return 0, false
	case "never", "none", "off", "disabled", "disable":
		return 0, true
	case "hourly", "hour":
		return time.Hour, true
	case "daily", "day":
		return 24 * time.Hour, true
	case "weekly", "week":
		return 24 * time.Hour, true
	case "monthly", "month":
		return 24 * time.Hour, true
	}
	if parsed, err := time.ParseDuration(value); err == nil {
		return parsed, true
	}
	if parsed, err := strconv.Atoi(value); err == nil {
		if parsed < 0 {
			return 0, false
		}
		return time.Duration(parsed) * time.Minute, true
	}
	return 0, false
}

func parseNotifyValue(raw interface{}) (time.Duration, bool) {
	switch v := raw.(type) {
	case string:
		return parseNotifyDuration(strings.TrimSpace(v))
	case int:
		if v < 0 {
			return 0, false
		}
		return time.Duration(v) * time.Minute, true
	case int64:
		if v < 0 {
			return 0, false
		}
		return time.Duration(v) * time.Minute, true
	case float64:
		if v < 0 {
			return 0, false
		}
		return time.Duration(int64(v)) * time.Minute, true
	case json.Number:
		if parsed, err := v.Int64(); err == nil && parsed >= 0 {
			return time.Duration(parsed) * time.Minute, true
		}
	}
	return 0, false
}
