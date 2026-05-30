package app

import (
	"compress/gzip"
	"context"
	"io"
	"os"
	"strings"
	"time"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
	"project-service-main/internal/ports"
)

type ProjectUseCase struct {
	repo         ports.ProjectRepository
	architecture ports.ArchitectureRepository
	boardRepo    ports.BoardRepository
	columnRepo   ports.ColumnRepository
	taskRepo     ports.TaskRepository
	storage      ports.FileStorage
	projectCache ports.ProjectCache
	featureStore ports.ProjectFeatureStore
}

type CreateProjectInput struct {
	UserID                uuid.UUID
	TemplateID            *uuid.UUID
	Title                 string
	Comment               *string
	BoardStyle            map[string]interface{}
	Status                map[string]interface{}
	Favorite              *bool
	VisibleForRoles       []string
	TaskReminderFrequency *string
	TaskReminderNextSend  *time.Time
}

type UpdateProjectInput struct {
	ID                    uuid.UUID
	UserID                uuid.UUID
	Title                 *string
	Comment               *string
	BoardStyle            *map[string]interface{}
	Status                *map[string]interface{}
	Favorite              *bool
	VisibleForRoles       *[]string
	TaskReminderFrequency *string
	TaskReminderNextSend  *time.Time
}

type CreateProjectTemplateInput struct {
	ProjectID   uuid.UUID
	UserID      uuid.UUID
	Name        string
	Description *string
	Comment     *string
	WhoCanUse   []uuid.UUID
}

type RecommendProjectTemplatesInput struct {
	UserID                  uuid.UUID
	Title                   *string
	Comment                 *string
	BoardStyle              map[string]interface{}
	Status                  map[string]interface{}
	VisibleForRoles         []string
	TaskReminderFrequency   *string
	ArchitectureLayers      []string
	ArchitectureSourceTypes []string
	Limit                   int
}

type FileUploadInput struct {
	ProjectID uuid.UUID
	UserID    uuid.UUID
	TempPath  string
	FileName  string
	Size      int64
	Sniff     []byte
}

type AvatarUploadInput struct {
	ProjectID uuid.UUID
	UserID    uuid.UUID
	TempPath  string
	FileName  string
	Size      int64
	Sniff     []byte
}

func NewProjectUseCase(
	repo ports.ProjectRepository,
	architecture ports.ArchitectureRepository,
	boardRepo ports.BoardRepository,
	columnRepo ports.ColumnRepository,
	taskRepo ports.TaskRepository,
	storage ports.FileStorage,
	projectCache ports.ProjectCache,
) *ProjectUseCase {
	return &ProjectUseCase{
		repo:         repo,
		architecture: architecture,
		boardRepo:    boardRepo,
		columnRepo:   columnRepo,
		taskRepo:     taskRepo,
		storage:      storage,
		projectCache: projectCache,
	}
}

func (uc *ProjectUseCase) SetFeatureStore(store ports.ProjectFeatureStore) {
	if uc == nil {
		return
	}
	uc.featureStore = store
}

func (uc *ProjectUseCase) CreateProject(ctx context.Context, input CreateProjectInput) (*domain.Project, error) {
	if input.UserID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}

	var (
		template         *domain.ProjectTemplate
		nestedBoardSpecs []templateBoardSpec
		err              error
	)
	if input.TemplateID != nil {
		template, err = uc.repo.GetTemplateByID(ctx, *input.TemplateID, input.UserID)
		if err != nil {
			return nil, err
		}
		nestedBoardSpecs, err = parseTemplateBoardSpecs(template.Structure[templateBoardsKey])
		if err != nil {
			return nil, err
		}
	}

	titleInput := input.Title
	if strings.TrimSpace(titleInput) == "" && template != nil {
		if val, ok := template.Structure["title"].(string); ok {
			titleInput = val
		}
	}
	title, err := validateRequiredText(titleInput, maxTitleLen)
	if err != nil {
		return nil, err
	}

	commentInput := input.Comment
	if commentInput == nil && template != nil {
		if val, ok := template.Structure["comment"].(string); ok {
			commentInput = &val
		}
	}
	comment, err := validateOptionalText(commentInput, maxCommentLen)
	if err != nil {
		return nil, err
	}

	boardStyleInput := input.BoardStyle
	if boardStyleInput == nil && template != nil {
		if val, ok := template.Structure["board_style"].(map[string]interface{}); ok {
			boardStyleInput = val
		}
	}
	boardStyle, err := validateBoardStyle(boardStyleInput)
	if err != nil {
		return nil, err
	}

	statusInput := input.Status
	if statusInput == nil && template != nil {
		statusInput = copyStatusWithoutOrder(template.Status)
	}
	status, err := validateStatusMap(statusInput)
	if err != nil {
		return nil, err
	}

	visibleRolesInput := input.VisibleForRoles
	if visibleRolesInput == nil && template != nil {
		visibleRolesInput = coerceTemplateRoleList(template.Structure["visible_for_roles"])
	}
	visibleRoles, err := validateRoleList(visibleRolesInput)
	if err != nil {
		return nil, err
	}

	favorite := input.Favorite
	if favorite == nil && template != nil {
		if val, ok := template.Structure["favorite"].(bool); ok {
			favorite = &val
		}
	}

	reminderFrequencyInput := input.TaskReminderFrequency
	if reminderFrequencyInput == nil && template != nil {
		if val, ok := template.Structure["task_reminder_frequency"].(string); ok {
			reminderFrequencyInput = &val
		}
	}
	reminderFrequency, err := validateOptionalText(reminderFrequencyInput, maxTaskReminderFrequencyLen)
	if err != nil {
		return nil, err
	}

	count, err := uc.repo.CountByUser(ctx, input.UserID)
	if err != nil {
		return nil, err
	}
	if count >= MaxProjectsPerUser {
		return nil, domain.ErrLimitExceeded
	}

	project := &domain.Project{
		ID:                    uuid.New(),
		UserID:                input.UserID,
		Title:                 title,
		Comment:               comment,
		BoardStyle:            boardStyle,
		Status:                status,
		Favorite:              favorite,
		VisibleForRoles:       visibleRoles,
		TaskReminderFrequency: reminderFrequency,
		TaskReminderNextSend:  input.TaskReminderNextSend,
		IsDeleted:             false,
	}

	if err := uc.repo.Create(ctx, project); err != nil {
		return nil, err
	}
	if _, err := createTemplateBoards(ctx, uc.boardRepo, uc.columnRepo, uc.taskRepo, project.ID, input.UserID, nestedBoardSpecs); err != nil {
		return nil, err
	}
	uc.setProjectsCache(ctx, input.UserID, project)
	syncProjectFeatures(ctx, uc.featureStore, project.ID)

	return project, nil
}

func (uc *ProjectUseCase) UpdateProject(ctx context.Context, input UpdateProjectInput) (*domain.Project, error) {
	if input.ID == uuid.Nil || input.UserID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}
	if input.Title == nil && input.Comment == nil && input.BoardStyle == nil && input.Status == nil && input.VisibleForRoles == nil && input.TaskReminderFrequency == nil && input.TaskReminderNextSend == nil && input.Favorite == nil {
		return nil, domain.ErrInvalidInput
	}

	var title *string
	if input.Title != nil {
		validatedTitle, err := validateRequiredText(*input.Title, maxTitleLen)
		if err != nil {
			return nil, err
		}
		title = &validatedTitle
	}
	comment, err := validateOptionalText(input.Comment, maxCommentLen)
	if err != nil {
		return nil, err
	}

	var boardStyle *map[string]interface{}
	if input.BoardStyle != nil {
		validated, err := validateBoardStyle(*input.BoardStyle)
		if err != nil {
			return nil, err
		}
		boardStyle = &validated
	}
	var status *map[string]interface{}
	if input.Status != nil {
		validated, err := validateStatusMap(*input.Status)
		if err != nil {
			return nil, err
		}
		status = &validated
	}
	var visibleRoles *[]string
	if input.VisibleForRoles != nil {
		validated, err := validateRoleList(*input.VisibleForRoles)
		if err != nil {
			return nil, err
		}
		visibleRoles = &validated
	}

	reminderFrequency, err := validateOptionalText(input.TaskReminderFrequency, maxTaskReminderFrequencyLen)
	if err != nil {
		return nil, err
	}

	update := &domain.ProjectUpdate{
		ID:                    input.ID,
		UserID:                input.UserID,
		Title:                 title,
		Comment:               comment,
		BoardStyle:            boardStyle,
		Status:                status,
		Favorite:              input.Favorite,
		VisibleForRoles:       visibleRoles,
		TaskReminderFrequency: reminderFrequency,
		TaskReminderNextSend:  input.TaskReminderNextSend,
	}

	if err := uc.repo.Update(ctx, update); err != nil {
		return nil, err
	}

	project, err := uc.repo.GetByID(ctx, input.ID, input.UserID)
	if err != nil {
		return nil, err
	}
	uc.setProjectsCache(ctx, input.UserID, project)
	syncProjectFeatures(ctx, uc.featureStore, project.ID)
	return project, nil
}

func (uc *ProjectUseCase) DeleteProject(ctx context.Context, id uuid.UUID, userID uuid.UUID) error {
	if id == uuid.Nil || userID == uuid.Nil {
		return domain.ErrInvalidInput
	}
	if err := uc.repo.Delete(ctx, id, userID); err != nil {
		return err
	}
	uc.invalidateProjectsCache(ctx, userID, id)
	syncProjectFeatures(ctx, uc.featureStore, id)
	return nil
}

func (uc *ProjectUseCase) GetProject(ctx context.Context, id uuid.UUID, userID uuid.UUID) (*domain.Project, error) {
	if id == uuid.Nil || userID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}
	project, err := uc.repo.GetByID(ctx, id, userID)
	if err != nil {
		return nil, err
	}
	files, err := uc.repo.ListFiles(ctx, id, userID)
	if err != nil {
		return nil, err
	}
	project.Files = files
	if err := uc.populateProjectStats(ctx, project, userID); err != nil {
		return nil, err
	}
	return project, nil
}

func (uc *ProjectUseCase) ListProjects(ctx context.Context, userID uuid.UUID) ([]*domain.Project, error) {
	if userID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}
	projects, err := uc.repo.ListByUser(ctx, userID)
	if err != nil {
		return nil, err
	}
	uc.setProjectsCache(ctx, userID, projects...)
	if err := uc.populateProjectsStats(ctx, projects, userID); err != nil {
		return nil, err
	}
	return projects, nil
}

func (uc *ProjectUseCase) ReorderProjects(ctx context.Context, userID uuid.UUID, orderedIDs []uuid.UUID) error {
	if userID == uuid.Nil {
		return domain.ErrInvalidInput
	}
	if len(orderedIDs) == 0 || len(orderedIDs) > MaxProjectsPerUser {
		return domain.ErrInvalidInput
	}

	seen := make(map[uuid.UUID]struct{}, len(orderedIDs))
	for _, id := range orderedIDs {
		if id == uuid.Nil {
			return domain.ErrInvalidInput
		}
		if _, exists := seen[id]; exists {
			return domain.ErrInvalidInput
		}
		seen[id] = struct{}{}
	}

	if err := uc.repo.Reorder(ctx, userID, orderedIDs); err != nil {
		return err
	}
	uc.invalidateProjectsCache(ctx, userID, orderedIDs...)
	return nil
}

func (uc *ProjectUseCase) CreateTemplateFromProject(ctx context.Context, input CreateProjectTemplateInput) (*domain.ProjectTemplate, error) {
	if input.ProjectID == uuid.Nil || input.UserID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}
	name, err := validateTemplateName(input.Name)
	if err != nil {
		return nil, err
	}
	description, err := validateTemplateOptionalText(input.Description, maxTemplateDescLen)
	if err != nil {
		return nil, err
	}
	comment, err := validateTemplateOptionalText(input.Comment, maxTemplateCommentLen)
	if err != nil {
		return nil, err
	}

	project, err := uc.repo.GetByID(ctx, input.ProjectID, input.UserID)
	if err != nil {
		return nil, err
	}

	structure := buildProjectTemplateStructure(project)
	if uc.boardRepo != nil && uc.columnRepo != nil {
		boards, err := uc.boardRepo.ListBoardsByProject(ctx, input.ProjectID, input.UserID)
		if err != nil {
			return nil, err
		}
		columnsByBoard := make(map[uuid.UUID][]*domain.Column, len(boards))
		tasksByColumn := make(map[uuid.UUID][]*domain.Task)
		for _, board := range boards {
			if board == nil {
				continue
			}
			columns, boardTasksByColumn, err := collectBoardTemplateChildren(ctx, uc.columnRepo, uc.taskRepo, input.ProjectID, board.ID, input.UserID)
			if err != nil {
				return nil, err
			}
			columnsByBoard[board.ID] = columns
			for columnID, tasks := range boardTasksByColumn {
				tasksByColumn[columnID] = tasks
			}
		}
		structure = buildProjectTemplateStructureWithBoards(project, boards, columnsByBoard, tasksByColumn)
	}

	template := &domain.ProjectTemplate{
		ID:          uuid.New(),
		AuthorID:    input.UserID,
		Name:        name,
		WhoCanUse:   input.WhoCanUse,
		Description: description,
		Comment:     comment,
		Structure:   structure,
		Status:      copyStatusWithoutOrder(project.Status),
	}
	if template.Structure, err = uc.enrichTemplateStructureWithArchitecture(ctx, input.ProjectID, input.UserID, template.Structure); err != nil {
		return nil, err
	}
	if err := uc.repo.CreateTemplate(ctx, template); err != nil {
		return nil, err
	}

	return template, nil
}

func (uc *ProjectUseCase) ListTemplates(ctx context.Context, userID uuid.UUID) ([]*domain.ProjectTemplate, error) {
	if userID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}
	return uc.repo.ListTemplates(ctx, userID)
}

func (uc *ProjectUseCase) GetTemplate(ctx context.Context, id uuid.UUID, userID uuid.UUID) (*domain.ProjectTemplate, error) {
	if id == uuid.Nil || userID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}
	return uc.repo.GetTemplateByID(ctx, id, userID)
}

func (uc *ProjectUseCase) DeleteTemplate(ctx context.Context, id uuid.UUID, userID uuid.UUID) error {
	if id == uuid.Nil || userID == uuid.Nil {
		return domain.ErrInvalidInput
	}
	return uc.repo.DeleteTemplate(ctx, id, userID)
}

func (uc *ProjectUseCase) UploadFile(ctx context.Context, input FileUploadInput) (*domain.ProjectFile, error) {
	if input.ProjectID == uuid.Nil || input.UserID == uuid.Nil || input.TempPath == "" || input.Size <= 0 {
		return nil, domain.ErrInvalidInput
	}
	if uc.storage == nil {
		return nil, domain.ErrInternal
	}

	if _, err := uc.repo.GetByID(ctx, input.ProjectID, input.UserID); err != nil {
		return nil, err
	}

	count, err := uc.repo.CountFiles(ctx, input.ProjectID, input.UserID)
	if err != nil {
		return nil, err
	}
	if count >= MaxFilesPerProject {
		return nil, domain.ErrLimitExceeded
	}

	fileType, err := validateFileUpload(input.TempPath, input.FileName, input.Size, input.Sniff)
	if err != nil {
		return nil, err
	}
	moderationHash, err := computeImageModerationHash(input.TempPath, fileType)
	if err != nil {
		return nil, err
	}

	fileID := uuid.New()
	fileReader, err := os.Open(input.TempPath)
	if err != nil {
		return nil, err
	}
	defer fileReader.Close()

	fileURL, err := uc.storage.SaveCompressed(ctx, input.ProjectID, fileID, fileReader)
	if err != nil {
		return nil, err
	}

	record := &domain.ProjectFile{
		ID:                fileID,
		ProjectID:         input.ProjectID,
		FileURL:           fileURL,
		FileType:          fileType,
		NeedsBlur:         false,
		ModerationPending: moderationHash != nil,
		ModerationHash:    moderationHash,
		UploadedAt:        time.Now().UTC(),
	}

	if err := uc.repo.AddFile(ctx, record, input.UserID); err != nil {
		_ = uc.storage.Delete(ctx, fileURL)
		return nil, err
	}

	return record, nil
}

func (uc *ProjectUseCase) UploadAvatar(ctx context.Context, input AvatarUploadInput) error {
	if input.ProjectID == uuid.Nil || input.UserID == uuid.Nil || input.TempPath == "" || input.Size <= 0 {
		return domain.ErrInvalidInput
	}
	if uc.storage == nil {
		return domain.ErrInternal
	}

	project, err := uc.repo.GetByID(ctx, input.ProjectID, input.UserID)
	if err != nil {
		return err
	}

	fileType, err := validateFileUpload(input.TempPath, input.FileName, input.Size, input.Sniff)
	if err != nil {
		return err
	}
	if !strings.HasPrefix(fileType, "image/") {
		return domain.ErrUnsupported
	}
	moderationHash, err := computeImageModerationHash(input.TempPath, fileType)
	if err != nil {
		return err
	}

	fileID := uuid.New()
	fileReader, err := os.Open(input.TempPath)
	if err != nil {
		return err
	}
	defer fileReader.Close()

	fileURL, err := uc.storage.SaveCompressed(ctx, input.ProjectID, fileID, fileReader)
	if err != nil {
		return err
	}

	if err := uc.repo.UpdateAvatar(ctx, input.ProjectID, input.UserID, fileURL, fileType, moderationHash, moderationHash != nil); err != nil {
		_ = uc.storage.Delete(ctx, fileURL)
		return err
	}
	uc.invalidateProjectsCache(ctx, input.UserID, input.ProjectID)

	if project.AvatarPath != nil && *project.AvatarPath != "" {
		_ = uc.storage.Delete(ctx, *project.AvatarPath)
	}

	return nil
}

func (uc *ProjectUseCase) ListFiles(ctx context.Context, projectID uuid.UUID, userID uuid.UUID) ([]*domain.ProjectFile, error) {
	if projectID == uuid.Nil || userID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}
	return uc.repo.ListFiles(ctx, projectID, userID)
}

func (uc *ProjectUseCase) OpenFile(ctx context.Context, fileID uuid.UUID, userID uuid.UUID) (*domain.ProjectFile, io.ReadCloser, error) {
	if fileID == uuid.Nil || userID == uuid.Nil {
		return nil, nil, domain.ErrInvalidInput
	}
	if uc.storage == nil {
		return nil, nil, domain.ErrInternal
	}

	file, err := uc.repo.GetFileByID(ctx, fileID, userID)
	if err != nil {
		return nil, nil, err
	}

	compressed, err := uc.storage.OpenCompressed(ctx, file.FileURL)
	if err != nil {
		return nil, nil, err
	}

	reader, err := gzip.NewReader(compressed)
	if err != nil {
		compressed.Close()
		return nil, nil, err
	}

	return file, &combinedReadCloser{reader: reader, closer: compressed}, nil
}

func (uc *ProjectUseCase) DeleteFile(ctx context.Context, fileID uuid.UUID, userID uuid.UUID) error {
	if fileID == uuid.Nil || userID == uuid.Nil {
		return domain.ErrInvalidInput
	}
	if uc.storage == nil {
		return domain.ErrInternal
	}

	file, err := uc.repo.GetFileByID(ctx, fileID, userID)
	if err != nil {
		return err
	}
	if err := uc.repo.DeleteFile(ctx, fileID, userID); err != nil {
		return err
	}
	if err := uc.storage.Delete(ctx, file.FileURL); err != nil {
		return err
	}
	return nil
}

func (uc *ProjectUseCase) OpenAvatar(ctx context.Context, projectID uuid.UUID, userID uuid.UUID) (string, io.ReadCloser, error) {
	if projectID == uuid.Nil || userID == uuid.Nil {
		return "", nil, domain.ErrInvalidInput
	}
	if uc.storage == nil {
		return "", nil, domain.ErrInternal
	}

	project, err := uc.repo.GetByID(ctx, projectID, userID)
	if err != nil {
		return "", nil, err
	}
	if project.AvatarPath == nil || project.AvatarFileType == nil || *project.AvatarPath == "" {
		return "", nil, domain.ErrNotFound
	}

	compressed, err := uc.storage.OpenCompressed(ctx, *project.AvatarPath)
	if err != nil {
		return "", nil, err
	}

	reader, err := gzip.NewReader(compressed)
	if err != nil {
		compressed.Close()
		return "", nil, err
	}

	return *project.AvatarFileType, &combinedReadCloser{reader: reader, closer: compressed}, nil
}

func (uc *ProjectUseCase) DeleteAvatar(ctx context.Context, projectID uuid.UUID, userID uuid.UUID) error {
	if projectID == uuid.Nil || userID == uuid.Nil {
		return domain.ErrInvalidInput
	}
	if uc.storage == nil {
		return domain.ErrInternal
	}

	project, err := uc.repo.GetByID(ctx, projectID, userID)
	if err != nil {
		return err
	}
	if project.AvatarPath == nil || *project.AvatarPath == "" {
		return domain.ErrNotFound
	}

	if err := uc.repo.ClearAvatar(ctx, projectID, userID); err != nil {
		return err
	}
	uc.invalidateProjectsCache(ctx, userID, projectID)
	if err := uc.storage.Delete(ctx, *project.AvatarPath); err != nil {
		return err
	}
	return nil
}

func (uc *ProjectUseCase) setProjectsCache(ctx context.Context, userID uuid.UUID, projects ...*domain.Project) {
	if uc.projectCache == nil || len(projects) == 0 {
		return
	}
	_ = uc.projectCache.SetMany(ctx, userID, projects)
}

func (uc *ProjectUseCase) invalidateProjectsCache(ctx context.Context, userID uuid.UUID, ids ...uuid.UUID) {
	if uc.projectCache == nil || len(ids) == 0 {
		return
	}
	_ = uc.projectCache.Invalidate(ctx, userID, ids)
}

func buildProjectTemplateStructure(project *domain.Project) map[string]interface{} {
	if project == nil {
		return nil
	}

	structure := map[string]interface{}{
		"title":       project.Title,
		"board_style": project.BoardStyle,
	}
	if project.Comment != nil {
		structure["comment"] = *project.Comment
	}
	if project.Favorite != nil {
		structure["favorite"] = *project.Favorite
	}
	if len(project.VisibleForRoles) > 0 {
		structure["visible_for_roles"] = project.VisibleForRoles
	}
	if project.TaskReminderFrequency != nil {
		structure["task_reminder_frequency"] = *project.TaskReminderFrequency
	}

	return structure
}

func coerceTemplateRoleList(raw any) []string {
	switch v := raw.(type) {
	case []string:
		out := make([]string, 0, len(v))
		for _, item := range v {
			trimmed := strings.TrimSpace(item)
			if trimmed != "" {
				out = append(out, trimmed)
			}
		}
		return out
	case []interface{}:
		out := make([]string, 0, len(v))
		for _, item := range v {
			str, ok := item.(string)
			if !ok {
				continue
			}
			trimmed := strings.TrimSpace(str)
			if trimmed != "" {
				out = append(out, trimmed)
			}
		}
		return out
	default:
		return nil
	}
}

type combinedReadCloser struct {
	reader *gzip.Reader
	closer io.Closer
}

func (c *combinedReadCloser) Read(p []byte) (int, error) {
	return c.reader.Read(p)
}

func (c *combinedReadCloser) Close() error {
	_ = c.reader.Close()
	return c.closer.Close()
}
