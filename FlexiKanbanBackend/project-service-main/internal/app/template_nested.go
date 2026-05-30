package app

import (
	"context"
	"sort"
	"strings"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
	"project-service-main/internal/ports"
)

const (
	templateBoardsKey  = "boards"
	templateColumnsKey = "columns"
	templateTasksKey   = "tasks"
	templateGroupKey   = "group_key"
)

type templateTaskSpec struct {
	Title           string
	Description     *string
	Comment         *string
	Status          map[string]interface{}
	VisibleForRoles []string
	Priority        *string
	Sprint          map[string]interface{}
	Difficulty      *string
	ColorIndication *string
	Assignees       []string
	AssigneesImg    []string
	Reviewers       []string
	Links           []string
	Favorite        *bool
	Done            *bool
	Style           map[string]interface{}
}

type templateColumnSpec struct {
	Title           string
	Comment         *string
	Color           map[string]interface{}
	Status          map[string]interface{}
	VisibleForRoles []string
	GroupKey        *string
	Tasks           []templateTaskSpec
}

type templateBoardSpec struct {
	Title         string
	Comment       *string
	Status        map[string]interface{}
	ParentID      *uuid.UUID
	BoardStyle    map[string]interface{}
	PersonalStyle map[string]interface{}
	BoardType     *string
	Columns       []templateColumnSpec
}

func buildTaskTemplateStructure(task *domain.Task) map[string]interface{} {
	if task == nil {
		return nil
	}
	snapshot := *task
	hydrateTaskDerivedFields(&snapshot)

	structure := map[string]interface{}{
		"title": snapshot.Title,
	}
	if snapshot.Description != nil {
		structure["description"] = *snapshot.Description
	}
	if snapshot.Comment != nil {
		structure["comment"] = *snapshot.Comment
	}
	if status := copyTaskStatusForTemplate(snapshot.Status); status != nil {
		structure["status"] = status
	}
	if len(snapshot.VisibleForRoles) > 0 {
		structure["visible_for_roles"] = append([]string(nil), snapshot.VisibleForRoles...)
	}
	if snapshot.Priority != nil {
		structure["priority"] = *snapshot.Priority
	}
	if snapshot.Sprint != nil {
		structure["sprint"] = cloneJSONMap(snapshot.Sprint)
	}
	if snapshot.Difficulty != nil {
		structure["difficulty"] = *snapshot.Difficulty
	}
	if snapshot.ColorIndication != nil {
		structure["color_indication"] = *snapshot.ColorIndication
	}
	if len(snapshot.Assignees) > 0 {
		structure["assignees"] = append([]string(nil), snapshot.Assignees...)
	}
	if len(snapshot.AssigneesImg) > 0 {
		structure["assignees_img"] = append([]string(nil), snapshot.AssigneesImg...)
	}
	if len(snapshot.Reviewers) > 0 {
		structure["reviewers"] = append([]string(nil), snapshot.Reviewers...)
	}
	if len(snapshot.Links) > 0 {
		structure["links"] = append([]string(nil), snapshot.Links...)
	}
	if snapshot.Favorite != nil {
		structure["favorite"] = *snapshot.Favorite
	}
	if snapshot.Done != nil {
		structure["done"] = *snapshot.Done
	}
	if snapshot.Style != nil {
		structure["style"] = cloneJSONMap(snapshot.Style)
	}
	return structure
}

func buildColumnTemplateStructureWithTasks(column *domain.Column, tasks []*domain.Task) map[string]interface{} {
	structure := map[string]interface{}{}
	base := buildColumnTemplateStructure(column)
	for key, value := range base {
		structure[key] = value
	}
	groupKey := extractTemplateColumnGroupKey(column)
	if groupKey != "" {
		structure[templateGroupKey] = groupKey
	}
	taskPayload := make([]interface{}, 0, len(tasks))
	for _, task := range tasks {
		if payload := buildTaskTemplateStructure(task); payload != nil {
			taskPayload = append(taskPayload, payload)
		}
	}
	if len(taskPayload) > 0 {
		structure[templateTasksKey] = taskPayload
	}
	return structure
}

func buildBoardTemplateStructureWithColumns(board *domain.Board, columns []*domain.Column, tasksByColumn map[uuid.UUID][]*domain.Task) map[string]interface{} {
	structure := map[string]interface{}{}
	base := buildTemplateStructure(board)
	for key, value := range base {
		structure[key] = value
	}
	columnPayload := make([]interface{}, 0, len(columns))
	for _, column := range columns {
		if column == nil {
			continue
		}
		payload := buildColumnTemplateStructureWithTasks(column, tasksByColumn[column.ID])
		if payload != nil {
			columnPayload = append(columnPayload, payload)
		}
	}
	if len(columnPayload) > 0 {
		structure[templateColumnsKey] = columnPayload
	}
	return structure
}

func buildProjectTemplateStructureWithBoards(project *domain.Project, boards []*domain.Board, columnsByBoard map[uuid.UUID][]*domain.Column, tasksByColumn map[uuid.UUID][]*domain.Task) map[string]interface{} {
	structure := map[string]interface{}{}
	base := buildProjectTemplateStructure(project)
	for key, value := range base {
		structure[key] = value
	}
	boardPayload := make([]interface{}, 0, len(boards))
	for _, board := range boards {
		if board == nil {
			continue
		}
		payload := buildBoardTemplateStructureWithColumns(board, columnsByBoard[board.ID], tasksByColumn)
		delete(payload, "parent_id")
		boardPayload = append(boardPayload, payload)
	}
	if len(boardPayload) > 0 {
		structure[templateBoardsKey] = boardPayload
	}
	return structure
}

func copyTaskStatusForTemplate(status map[string]interface{}) map[string]interface{} {
	copied := copyStatusWithoutOrder(status)
	if copied == nil {
		return nil
	}
	for _, key := range []string{"favorite", "done", "assignees", "assignees_img", "reviewers", "links", "style"} {
		delete(copied, key)
	}
	if len(copied) == 0 {
		return nil
	}
	return copied
}

func extractTemplateColumnGroupKey(column *domain.Column) string {
	if column == nil || len(column.Position) == 0 {
		return defaultColumnGroupKey
	}
	if _, ok := column.Position[defaultColumnGroupKey]; ok {
		return defaultColumnGroupKey
	}
	keys := make([]string, 0, len(column.Position))
	for key := range column.Position {
		trimmed := strings.TrimSpace(key)
		if trimmed != "" {
			keys = append(keys, trimmed)
		}
	}
	if len(keys) == 0 {
		return defaultColumnGroupKey
	}
	sort.Strings(keys)
	return keys[0]
}

func parseTemplateBoardSpecs(raw any) ([]templateBoardSpec, error) {
	items, err := coerceTemplateObjectList(raw)
	if err != nil || len(items) == 0 {
		return nil, err
	}
	specs := make([]templateBoardSpec, 0, len(items))
	for _, item := range items {
		title, ok := item["title"].(string)
		if !ok {
			return nil, domain.ErrInvalidInput
		}
		spec := templateBoardSpec{Title: title}
		if spec.Comment, err = optionalTemplateString(item, "comment"); err != nil {
			return nil, err
		}
		if spec.Status, err = optionalTemplateMap(item, "status"); err != nil {
			return nil, err
		}
		if spec.BoardStyle, err = optionalTemplateMap(item, "board_style"); err != nil {
			return nil, err
		}
		if spec.PersonalStyle, err = optionalTemplateMap(item, "personal_style"); err != nil {
			return nil, err
		}
		if spec.BoardType, err = optionalTemplateString(item, "board_type"); err != nil {
			return nil, err
		}
		if spec.ParentID, err = optionalTemplateUUID(item, "parent_id"); err != nil {
			return nil, err
		}
		if spec.Columns, err = parseTemplateColumnSpecs(item[templateColumnsKey]); err != nil {
			return nil, err
		}
		specs = append(specs, spec)
	}
	return specs, nil
}

func parseTemplateColumnSpecs(raw any) ([]templateColumnSpec, error) {
	items, err := coerceTemplateObjectList(raw)
	if err != nil || len(items) == 0 {
		return nil, err
	}
	specs := make([]templateColumnSpec, 0, len(items))
	for _, item := range items {
		title, ok := item["title"].(string)
		if !ok {
			return nil, domain.ErrInvalidInput
		}
		spec := templateColumnSpec{Title: title}
		if spec.Comment, err = optionalTemplateString(item, "comment"); err != nil {
			return nil, err
		}
		if spec.Color, err = optionalTemplateMap(item, "color"); err != nil {
			return nil, err
		}
		if spec.Status, err = optionalTemplateMap(item, "status"); err != nil {
			return nil, err
		}
		if spec.VisibleForRoles, err = optionalTemplateStringList(item, "visible_for_roles"); err != nil {
			return nil, err
		}
		if spec.GroupKey, err = optionalTemplateString(item, templateGroupKey); err != nil {
			return nil, err
		}
		if spec.Tasks, err = parseTemplateTaskSpecs(item[templateTasksKey]); err != nil {
			return nil, err
		}
		specs = append(specs, spec)
	}
	return specs, nil
}

func parseTemplateTaskSpecs(raw any) ([]templateTaskSpec, error) {
	items, err := coerceTemplateObjectList(raw)
	if err != nil || len(items) == 0 {
		return nil, err
	}
	specs := make([]templateTaskSpec, 0, len(items))
	for _, item := range items {
		title, ok := item["title"].(string)
		if !ok {
			return nil, domain.ErrInvalidInput
		}
		spec := templateTaskSpec{Title: title}
		if spec.Description, err = optionalTemplateString(item, "description"); err != nil {
			return nil, err
		}
		if spec.Comment, err = optionalTemplateString(item, "comment"); err != nil {
			return nil, err
		}
		if spec.Status, err = optionalTemplateMap(item, "status"); err != nil {
			return nil, err
		}
		if spec.VisibleForRoles, err = optionalTemplateStringList(item, "visible_for_roles"); err != nil {
			return nil, err
		}
		if spec.Priority, err = optionalTemplateString(item, "priority"); err != nil {
			return nil, err
		}
		if spec.Sprint, err = optionalTemplateMap(item, "sprint"); err != nil {
			return nil, err
		}
		if spec.Difficulty, err = optionalTemplateString(item, "difficulty"); err != nil {
			return nil, err
		}
		if spec.ColorIndication, err = optionalTemplateString(item, "color_indication"); err != nil {
			return nil, err
		}
		if spec.Assignees, err = optionalTemplateStringList(item, "assignees"); err != nil {
			return nil, err
		}
		if spec.AssigneesImg, err = optionalTemplateStringList(item, "assignees_img"); err != nil {
			return nil, err
		}
		if spec.Reviewers, err = optionalTemplateStringList(item, "reviewers"); err != nil {
			return nil, err
		}
		if spec.Links, err = optionalTemplateStringList(item, "links"); err != nil {
			return nil, err
		}
		if spec.Favorite, err = optionalTemplateBool(item, "favorite"); err != nil {
			return nil, err
		}
		if spec.Done, err = optionalTemplateBool(item, "done"); err != nil {
			return nil, err
		}
		if spec.Style, err = optionalTemplateMap(item, "style"); err != nil {
			return nil, err
		}
		specs = append(specs, spec)
	}
	return specs, nil
}

func coerceTemplateObjectList(raw any) ([]map[string]interface{}, error) {
	switch items := raw.(type) {
	case nil:
		return nil, nil
	case []map[string]interface{}:
		return items, nil
	case []interface{}:
		result := make([]map[string]interface{}, 0, len(items))
		for _, item := range items {
			mapped, ok := item.(map[string]interface{})
			if !ok {
				return nil, domain.ErrInvalidInput
			}
			result = append(result, mapped)
		}
		return result, nil
	default:
		return nil, domain.ErrInvalidInput
	}
}

func optionalTemplateString(raw map[string]interface{}, key string) (*string, error) {
	value, exists := raw[key]
	if !exists || value == nil {
		return nil, nil
	}
	str, ok := value.(string)
	if !ok {
		return nil, domain.ErrInvalidInput
	}
	return &str, nil
}

func optionalTemplateBool(raw map[string]interface{}, key string) (*bool, error) {
	value, exists := raw[key]
	if !exists || value == nil {
		return nil, nil
	}
	parsed, ok := value.(bool)
	if !ok {
		return nil, domain.ErrInvalidInput
	}
	return &parsed, nil
}

func optionalTemplateMap(raw map[string]interface{}, key string) (map[string]interface{}, error) {
	value, exists := raw[key]
	if !exists || value == nil {
		return nil, nil
	}
	mapped, ok := value.(map[string]interface{})
	if !ok {
		return nil, domain.ErrInvalidInput
	}
	return cloneJSONMap(mapped), nil
}

func optionalTemplateStringList(raw map[string]interface{}, key string) ([]string, error) {
	value, exists := raw[key]
	if !exists || value == nil {
		return nil, nil
	}
	switch list := value.(type) {
	case []string:
		return append([]string(nil), list...), nil
	case []interface{}:
		return coerceStringList(list), nil
	default:
		return nil, domain.ErrInvalidInput
	}
}

func optionalTemplateUUID(raw map[string]interface{}, key string) (*uuid.UUID, error) {
	value, exists := raw[key]
	if !exists || value == nil {
		return nil, nil
	}
	str, ok := value.(string)
	if !ok {
		return nil, domain.ErrInvalidInput
	}
	parsed, err := uuid.Parse(strings.TrimSpace(str))
	if err != nil {
		return nil, domain.ErrInvalidInput
	}
	return &parsed, nil
}

func collectBoardTemplateChildren(ctx context.Context, columnRepo ports.ColumnRepository, taskRepo ports.TaskRepository, projectID uuid.UUID, boardID uuid.UUID, userID uuid.UUID) ([]*domain.Column, map[uuid.UUID][]*domain.Task, error) {
	if columnRepo == nil {
		return nil, nil, nil
	}
	columns, err := columnRepo.ListColumnsByBoard(ctx, boardID, projectID, userID, defaultColumnGroupKey)
	if err != nil {
		return nil, nil, err
	}
	tasksByColumn := make(map[uuid.UUID][]*domain.Task)
	if taskRepo == nil {
		return columns, tasksByColumn, nil
	}
	tasks, err := taskRepo.ListTasksByBoard(ctx, boardID, projectID, userID)
	if err != nil {
		return nil, nil, err
	}
	for _, task := range tasks {
		if task == nil || task.ColumnID == nil {
			continue
		}
		tasksByColumn[*task.ColumnID] = append(tasksByColumn[*task.ColumnID], task)
	}
	return columns, tasksByColumn, nil
}

func createTemplateBoards(ctx context.Context, boardRepo ports.BoardRepository, columnRepo ports.ColumnRepository, taskRepo ports.TaskRepository, projectID uuid.UUID, userID uuid.UUID, specs []templateBoardSpec) ([]*domain.Board, error) {
	if len(specs) == 0 {
		return nil, nil
	}
	if boardRepo == nil {
		return nil, domain.ErrInternal
	}
	created := make([]*domain.Board, 0, len(specs))
	for _, spec := range specs {
		board, err := createTemplateBoard(ctx, boardRepo, columnRepo, taskRepo, projectID, userID, spec)
		if err != nil {
			return nil, err
		}
		created = append(created, board)
	}
	return created, nil
}

func createTemplateBoard(ctx context.Context, boardRepo ports.BoardRepository, columnRepo ports.ColumnRepository, taskRepo ports.TaskRepository, projectID uuid.UUID, userID uuid.UUID, spec templateBoardSpec) (*domain.Board, error) {
	validTitle, err := validateRequiredText(spec.Title, maxTitleLen)
	if err != nil {
		return nil, err
	}
	validComment, err := validateOptionalText(spec.Comment, maxCommentLen)
	if err != nil {
		return nil, err
	}
	validBoardStyle, err := validateBoardStyle(spec.BoardStyle)
	if err != nil {
		return nil, err
	}
	validPersonalStyle, err := validateBoardStyle(spec.PersonalStyle)
	if err != nil {
		return nil, err
	}
	status := copyStatusWithoutOrder(spec.Status)
	status, err = validateStatus(status)
	if err != nil {
		return nil, err
	}

	boardType := defaultBoardType
	if spec.BoardType != nil && strings.TrimSpace(*spec.BoardType) != "" {
		boardType, err = validateBoardType(*spec.BoardType)
		if err != nil {
			return nil, err
		}
	} else if status != nil {
		if rawBoardType, ok := status["type"].(string); ok && strings.TrimSpace(rawBoardType) != "" {
			boardType = strings.TrimSpace(rawBoardType)
		}
	}
	status = ensureStatusKey(status, "type", boardType)

	board := &domain.Board{
		ID:            uuid.New(),
		ProjectID:     projectID,
		UserID:        userID,
		Title:         validTitle,
		Comment:       validComment,
		Status:        status,
		ParentID:      spec.ParentID,
		BoardStyle:    validBoardStyle,
		PersonalStyle: validPersonalStyle,
		IsDeleted:     false,
	}
	if err := boardRepo.CreateBoard(ctx, board); err != nil {
		return nil, err
	}
	if _, err := createTemplateColumns(ctx, columnRepo, taskRepo, projectID, board.ID, userID, spec.Columns); err != nil {
		return nil, err
	}
	return board, nil
}

func createTemplateColumns(ctx context.Context, columnRepo ports.ColumnRepository, taskRepo ports.TaskRepository, projectID uuid.UUID, boardID uuid.UUID, userID uuid.UUID, specs []templateColumnSpec) ([]*domain.Column, error) {
	if len(specs) == 0 {
		return nil, nil
	}
	if columnRepo == nil {
		return nil, domain.ErrInternal
	}
	created := make([]*domain.Column, 0, len(specs))
	for _, spec := range specs {
		column, err := createTemplateColumn(ctx, columnRepo, taskRepo, projectID, boardID, userID, spec)
		if err != nil {
			return nil, err
		}
		created = append(created, column)
	}
	return created, nil
}

func createTemplateColumn(ctx context.Context, columnRepo ports.ColumnRepository, taskRepo ports.TaskRepository, projectID uuid.UUID, boardID uuid.UUID, userID uuid.UUID, spec templateColumnSpec) (*domain.Column, error) {
	groupKey, err := normalizeColumnGroupKey(spec.GroupKey)
	if err != nil {
		return nil, err
	}
	validTitle, err := validateRequiredText(spec.Title, maxTitleLen)
	if err != nil {
		return nil, err
	}
	validComment, err := validateOptionalText(spec.Comment, maxCommentLen)
	if err != nil {
		return nil, err
	}
	validColor, err := validateColumnColor(spec.Color)
	if err != nil {
		return nil, err
	}
	validStatus, err := validateColumnStatus(cloneJSONMap(spec.Status))
	if err != nil {
		return nil, err
	}
	validRoles, err := validateRoleList(spec.VisibleForRoles)
	if err != nil {
		return nil, err
	}

	column := &domain.Column{
		ID:              uuid.New(),
		BoardID:         boardID,
		Title:           validTitle,
		Comment:         validComment,
		Color:           validColor,
		Status:          validStatus,
		VisibleForRoles: validRoles,
		IsDeleted:       false,
	}
	if err := columnRepo.CreateColumn(ctx, column, projectID, userID, groupKey); err != nil {
		return nil, err
	}
	if _, err := createTemplateTasks(ctx, taskRepo, projectID, boardID, column.ID, userID, spec.Tasks); err != nil {
		return nil, err
	}
	return column, nil
}

func createTemplateTasks(ctx context.Context, taskRepo ports.TaskRepository, projectID uuid.UUID, boardID uuid.UUID, columnID uuid.UUID, userID uuid.UUID, specs []templateTaskSpec) ([]*domain.Task, error) {
	if len(specs) == 0 {
		return nil, nil
	}
	if taskRepo == nil {
		return nil, domain.ErrInternal
	}
	created := make([]*domain.Task, 0, len(specs))
	for _, spec := range specs {
		task, err := createTemplateTask(ctx, taskRepo, projectID, boardID, columnID, userID, spec)
		if err != nil {
			return nil, err
		}
		created = append(created, task)
	}
	return created, nil
}

func createTemplateTask(ctx context.Context, taskRepo ports.TaskRepository, projectID uuid.UUID, boardID uuid.UUID, columnID uuid.UUID, userID uuid.UUID, spec templateTaskSpec) (*domain.Task, error) {
	validTitle, err := validateRequiredText(spec.Title, maxTitleLen)
	if err != nil {
		return nil, err
	}
	validDescription, err := validateOptionalText(spec.Description, maxCommentLen)
	if err != nil {
		return nil, err
	}
	validComment, err := validateOptionalText(spec.Comment, maxCommentLen)
	if err != nil {
		return nil, err
	}
	validPriority, err := validateTaskPriority(spec.Priority)
	if err != nil {
		return nil, err
	}
	validDifficulty, err := validateTaskDifficulty(spec.Difficulty)
	if err != nil {
		return nil, err
	}
	validColor, err := validateTaskColor(spec.ColorIndication)
	if err != nil {
		return nil, err
	}
	validSprint, err := validateTaskSprint(cloneJSONMap(spec.Sprint))
	if err != nil {
		return nil, err
	}
	validVisibleRoles, err := validateRoleList(spec.VisibleForRoles)
	if err != nil {
		return nil, err
	}
	validAssignees, err := validateUUIDStringList(spec.Assignees, maxRolesPerEntity)
	if err != nil {
		return nil, err
	}
	validAssigneesImg, err := validateLinkList(spec.AssigneesImg)
	if err != nil {
		return nil, err
	}
	validReviewers, err := validateUUIDStringList(spec.Reviewers, maxRolesPerEntity)
	if err != nil {
		return nil, err
	}
	validLinks, err := validateLinkList(spec.Links)
	if err != nil {
		return nil, err
	}
	validStyle, err := validateBoardStyle(cloneJSONMap(spec.Style))
	if err != nil {
		return nil, err
	}
	status, err := validateTaskStatus(copyTaskStatusForTemplate(spec.Status))
	if err != nil {
		return nil, err
	}
	status = mergeTaskStatus(status, taskStatusFields{
		Favorite:     spec.Favorite,
		Done:         spec.Done,
		Assignees:    validAssignees,
		AssigneesImg: validAssigneesImg,
		Reviewers:    validReviewers,
		Links:        validLinks,
		Style:        validStyle,
	})
	status, err = validateTaskStatus(status)
	if err != nil {
		return nil, err
	}

	task := &domain.Task{
		ID:              uuid.New(),
		BoardID:         boardID,
		ColumnID:        &columnID,
		Title:           validTitle,
		Description:     validDescription,
		Comment:         validComment,
		IsDeleted:       false,
		Status:          status,
		VisibleForRoles: validVisibleRoles,
		Priority:        validPriority,
		Sprint:          validSprint,
		Difficulty:      validDifficulty,
		ColorIndication: validColor,
	}
	if err := taskRepo.CreateTask(ctx, task, projectID, userID, columnID); err != nil {
		return nil, err
	}
	hydrateTaskDerivedFields(task)
	return task, nil
}
