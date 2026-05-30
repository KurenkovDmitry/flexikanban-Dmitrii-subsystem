package app

import (
	"context"
	"testing"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
)

type nestedProjectRepoMock struct {
	project         *domain.Project
	template        *domain.ProjectTemplate
	createdProject  *domain.Project
	createdTemplate *domain.ProjectTemplate
}

func (m *nestedProjectRepoMock) Create(_ context.Context, project *domain.Project) error {
	m.createdProject = project
	return nil
}

func (m *nestedProjectRepoMock) Update(context.Context, *domain.ProjectUpdate) error { return nil }
func (m *nestedProjectRepoMock) Delete(context.Context, uuid.UUID, uuid.UUID) error  { return nil }
func (m *nestedProjectRepoMock) GetByID(context.Context, uuid.UUID, uuid.UUID) (*domain.Project, error) {
	return m.project, nil
}
func (m *nestedProjectRepoMock) GetByIDs(context.Context, []uuid.UUID, uuid.UUID) ([]*domain.Project, error) {
	return nil, nil
}
func (m *nestedProjectRepoMock) ListByUser(context.Context, uuid.UUID) ([]*domain.Project, error) {
	return nil, nil
}
func (m *nestedProjectRepoMock) CountByUser(context.Context, uuid.UUID) (int, error)   { return 0, nil }
func (m *nestedProjectRepoMock) Reorder(context.Context, uuid.UUID, []uuid.UUID) error { return nil }
func (m *nestedProjectRepoMock) CreateTemplate(_ context.Context, template *domain.ProjectTemplate) error {
	m.createdTemplate = template
	return nil
}
func (m *nestedProjectRepoMock) GetTemplateByID(context.Context, uuid.UUID, uuid.UUID) (*domain.ProjectTemplate, error) {
	return m.template, nil
}
func (m *nestedProjectRepoMock) ListTemplates(context.Context, uuid.UUID) ([]*domain.ProjectTemplate, error) {
	return nil, nil
}
func (m *nestedProjectRepoMock) DeleteTemplate(context.Context, uuid.UUID, uuid.UUID) error {
	return nil
}
func (m *nestedProjectRepoMock) AddFile(context.Context, *domain.ProjectFile, uuid.UUID) error {
	return nil
}
func (m *nestedProjectRepoMock) GetFileByID(context.Context, uuid.UUID, uuid.UUID) (*domain.ProjectFile, error) {
	return nil, nil
}
func (m *nestedProjectRepoMock) ListFiles(context.Context, uuid.UUID, uuid.UUID) ([]*domain.ProjectFile, error) {
	return nil, nil
}
func (m *nestedProjectRepoMock) CountFiles(context.Context, uuid.UUID, uuid.UUID) (int, error) {
	return 0, nil
}
func (m *nestedProjectRepoMock) DeleteFile(context.Context, uuid.UUID, uuid.UUID) error { return nil }
func (m *nestedProjectRepoMock) UpdateAvatar(context.Context, uuid.UUID, uuid.UUID, string, string, *string, bool) error {
	return nil
}
func (m *nestedProjectRepoMock) ClearAvatar(context.Context, uuid.UUID, uuid.UUID) error { return nil }

type nestedBoardRepoMock struct {
	board           *domain.Board
	boards          []*domain.Board
	template        *domain.BoardTemplate
	createdBoards   []*domain.Board
	createdTemplate *domain.BoardTemplate
}

func (m *nestedBoardRepoMock) CreateBoard(_ context.Context, board *domain.Board) error {
	m.createdBoards = append(m.createdBoards, cloneBoard(board))
	return nil
}
func (m *nestedBoardRepoMock) UpdateBoard(context.Context, *domain.BoardUpdate) error { return nil }
func (m *nestedBoardRepoMock) DeleteBoard(context.Context, uuid.UUID, uuid.UUID, uuid.UUID) error {
	return nil
}
func (m *nestedBoardRepoMock) GetBoardByID(context.Context, uuid.UUID, uuid.UUID, uuid.UUID) (*domain.Board, error) {
	return m.board, nil
}
func (m *nestedBoardRepoMock) ListBoardsByProject(context.Context, uuid.UUID, uuid.UUID) ([]*domain.Board, error) {
	return m.boards, nil
}
func (m *nestedBoardRepoMock) ReorderBoards(context.Context, uuid.UUID, uuid.UUID, []uuid.UUID) error {
	return nil
}
func (m *nestedBoardRepoMock) AddBoardFile(context.Context, *domain.BoardFile, uuid.UUID) error {
	return nil
}
func (m *nestedBoardRepoMock) GetBoardFileByID(context.Context, uuid.UUID, uuid.UUID) (*domain.BoardFile, error) {
	return nil, nil
}
func (m *nestedBoardRepoMock) ListBoardFiles(context.Context, uuid.UUID, uuid.UUID) ([]*domain.BoardFile, error) {
	return nil, nil
}
func (m *nestedBoardRepoMock) CountBoardFiles(context.Context, uuid.UUID, uuid.UUID) (int, error) {
	return 0, nil
}
func (m *nestedBoardRepoMock) DeleteBoardFile(context.Context, uuid.UUID, uuid.UUID) error {
	return nil
}
func (m *nestedBoardRepoMock) CreateTemplate(_ context.Context, template *domain.BoardTemplate) error {
	m.createdTemplate = template
	return nil
}
func (m *nestedBoardRepoMock) GetTemplateByID(context.Context, uuid.UUID, uuid.UUID) (*domain.BoardTemplate, error) {
	return m.template, nil
}
func (m *nestedBoardRepoMock) ListTemplates(context.Context, uuid.UUID) ([]*domain.BoardTemplate, error) {
	return nil, nil
}
func (m *nestedBoardRepoMock) DeleteTemplate(context.Context, uuid.UUID, uuid.UUID) error { return nil }

type nestedColumnRepoMock struct {
	column          *domain.Column
	columnsByBoard  map[uuid.UUID][]*domain.Column
	template        *domain.ColumnTemplate
	createdColumns  []*domain.Column
	createdTemplate *domain.ColumnTemplate
}

func (m *nestedColumnRepoMock) CreateColumn(_ context.Context, column *domain.Column, _ uuid.UUID, _ uuid.UUID, groupKey string) error {
	clone := cloneColumn(column)
	clone.Position = map[string]int{groupKey: len(m.createdColumns) + 1}
	m.createdColumns = append(m.createdColumns, clone)
	if m.columnsByBoard == nil {
		m.columnsByBoard = make(map[uuid.UUID][]*domain.Column)
	}
	m.columnsByBoard[column.BoardID] = append(m.columnsByBoard[column.BoardID], clone)
	return nil
}
func (m *nestedColumnRepoMock) UpdateColumn(context.Context, *domain.ColumnUpdate) error { return nil }
func (m *nestedColumnRepoMock) DeleteColumn(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID) error {
	return nil
}
func (m *nestedColumnRepoMock) GetColumnByID(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID) (*domain.Column, error) {
	return m.column, nil
}
func (m *nestedColumnRepoMock) ListColumnsByBoard(_ context.Context, boardID uuid.UUID, _ uuid.UUID, _ uuid.UUID, _ string) ([]*domain.Column, error) {
	return m.columnsByBoard[boardID], nil
}
func (m *nestedColumnRepoMock) ReorderColumns(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, string, []uuid.UUID) error {
	return nil
}
func (m *nestedColumnRepoMock) CreateColumnTemplate(_ context.Context, template *domain.ColumnTemplate) error {
	m.createdTemplate = template
	return nil
}
func (m *nestedColumnRepoMock) GetColumnTemplateByID(context.Context, uuid.UUID, uuid.UUID) (*domain.ColumnTemplate, error) {
	return m.template, nil
}
func (m *nestedColumnRepoMock) ListColumnTemplates(context.Context, uuid.UUID) ([]*domain.ColumnTemplate, error) {
	return nil, nil
}
func (m *nestedColumnRepoMock) DeleteColumnTemplate(context.Context, uuid.UUID, uuid.UUID) error {
	return nil
}

type nestedTaskRepoMock struct {
	tasksByBoard map[uuid.UUID][]*domain.Task
	createdTasks []*domain.Task
}

func (m *nestedTaskRepoMock) CreateTask(_ context.Context, task *domain.Task, _ uuid.UUID, _ uuid.UUID, _ uuid.UUID) error {
	clone := cloneTask(task)
	m.createdTasks = append(m.createdTasks, clone)
	if m.tasksByBoard == nil {
		m.tasksByBoard = make(map[uuid.UUID][]*domain.Task)
	}
	m.tasksByBoard[task.BoardID] = append(m.tasksByBoard[task.BoardID], clone)
	return nil
}
func (m *nestedTaskRepoMock) UpdateTask(context.Context, *domain.TaskUpdate) error { return nil }
func (m *nestedTaskRepoMock) DeleteTask(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID) error {
	return nil
}
func (m *nestedTaskRepoMock) GetTaskByID(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID) (*domain.Task, error) {
	return nil, nil
}
func (m *nestedTaskRepoMock) GetTasksByIDs(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, []uuid.UUID) ([]*domain.Task, error) {
	return nil, nil
}
func (m *nestedTaskRepoMock) ListTasksByBoard(_ context.Context, boardID uuid.UUID, _ uuid.UUID, _ uuid.UUID) ([]*domain.Task, error) {
	return m.tasksByBoard[boardID], nil
}
func (m *nestedTaskRepoMock) ListTasksBySubProjectID(context.Context, uuid.UUID, uuid.UUID) ([]*domain.Task, error) {
	return nil, nil
}
func (m *nestedTaskRepoMock) MoveTask(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID, []uuid.UUID, *int) error {
	return nil
}
func (m *nestedTaskRepoMock) AddTaskFile(context.Context, *domain.TaskFile, uuid.UUID, uuid.UUID) error {
	return nil
}
func (m *nestedTaskRepoMock) GetTaskFileByID(context.Context, uuid.UUID, uuid.UUID) (*domain.TaskFile, error) {
	return nil, nil
}
func (m *nestedTaskRepoMock) ListTaskFiles(context.Context, uuid.UUID, uuid.UUID) ([]*domain.TaskFile, error) {
	return nil, nil
}
func (m *nestedTaskRepoMock) CountTaskFiles(context.Context, uuid.UUID, uuid.UUID) (int, error) {
	return 0, nil
}
func (m *nestedTaskRepoMock) DeleteTaskFile(context.Context, uuid.UUID, uuid.UUID) error { return nil }
func (m *nestedTaskRepoMock) UpsertTaskKanoAnalysis(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID, string, *int64, *string) error {
	return nil
}
func (m *nestedTaskRepoMock) UpsertTaskMoscowAnalysis(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID, string, *int64, *string) error {
	return nil
}
func (m *nestedTaskRepoMock) GetTaskKanoAnalysis(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID) (*domain.TaskAnalysisAspect, error) {
	return nil, nil
}
func (m *nestedTaskRepoMock) GetTaskMoscowAnalysis(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID) (*domain.TaskAnalysisAspect, error) {
	return nil, nil
}

func TestColumnTemplatePreservesTasks(t *testing.T) {
	t.Parallel()

	projectID := uuid.New()
	boardID := uuid.New()
	columnID := uuid.New()
	userID := uuid.New()
	columnRepo := &nestedColumnRepoMock{
		column: &domain.Column{
			ID:       columnID,
			BoardID:  boardID,
			Title:    "In Progress",
			Color:    map[string]interface{}{"hex": "#F59E0B"},
			Position: map[string]int{"delivery": 2},
		},
	}
	taskRepo := &nestedTaskRepoMock{
		tasksByBoard: map[uuid.UUID][]*domain.Task{
			boardID: {
				{ID: uuid.New(), BoardID: boardID, ColumnID: &columnID, Title: "Implement endpoint", Status: map[string]interface{}{"done": false}},
			},
		},
	}
	uc := NewColumnUseCase(columnRepo)
	uc.SetTaskRepository(taskRepo)

	template, err := uc.CreateTemplateFromColumn(context.Background(), CreateColumnTemplateInput{
		ColumnID:  columnID,
		BoardID:   boardID,
		ProjectID: projectID,
		UserID:    userID,
		Name:      "Working column",
	})
	if err != nil {
		t.Fatalf("expected.error=nil actual.error=%v", err)
	}
	if template == nil || columnRepo.createdTemplate == nil {
		t.Fatalf("expected created column template")
	}
	tasks, ok := columnRepo.createdTemplate.Structure[templateTasksKey].([]interface{})
	if !ok || len(tasks) != 1 {
		t.Fatalf("expected.oneTask actual=%v", columnRepo.createdTemplate.Structure[templateTasksKey])
	}
	columnRepo.template = template
	title := "Implementation"
	createdColumn, err := uc.CreateColumnFromTemplate(context.Background(), CreateColumnFromTemplateInput{
		ProjectID:  projectID,
		BoardID:    boardID,
		UserID:     userID,
		TemplateID: template.ID,
		Title:      &title,
	})
	if err != nil {
		t.Fatalf("expected.error=nil actual.error=%v", err)
	}
	if createdColumn == nil || len(taskRepo.createdTasks) != 1 {
		t.Fatalf("expected.createdTask=1 actual=%d", len(taskRepo.createdTasks))
	}
	if taskRepo.createdTasks[0].Title != "Implement endpoint" {
		t.Fatalf("expected.taskTitle=Implement endpoint actual=%s", taskRepo.createdTasks[0].Title)
	}
}

func TestBoardTemplatePreservesColumnsAndTasks(t *testing.T) {
	t.Parallel()

	projectID := uuid.New()
	boardID := uuid.New()
	columnID := uuid.New()
	userID := uuid.New()
	boardRepo := &nestedBoardRepoMock{
		board: &domain.Board{ID: boardID, ProjectID: projectID, UserID: userID, Title: "Delivery", Status: map[string]interface{}{"type": "kanban"}},
	}
	columnRepo := &nestedColumnRepoMock{
		columnsByBoard: map[uuid.UUID][]*domain.Column{
			boardID: {
				{ID: columnID, BoardID: boardID, Title: "Backlog", Color: map[string]interface{}{"hex": "#94A3B8"}, Position: map[string]int{"default": 1}},
			},
		},
	}
	taskRepo := &nestedTaskRepoMock{
		tasksByBoard: map[uuid.UUID][]*domain.Task{
			boardID: {
				{ID: uuid.New(), BoardID: boardID, ColumnID: &columnID, Title: "Clarify scope", Status: map[string]interface{}{"done": false}},
			},
		},
	}
	uc := NewBoardUseCase(boardRepo, nil)
	uc.SetColumnRepository(columnRepo)
	uc.SetTaskRepository(taskRepo)

	template, err := uc.CreateTemplateFromBoard(context.Background(), CreateBoardTemplateInput{
		BoardID:   boardID,
		ProjectID: projectID,
		UserID:    userID,
		Name:      "Delivery board",
	})
	if err != nil {
		t.Fatalf("expected.error=nil actual.error=%v", err)
	}
	if template == nil || boardRepo.createdTemplate == nil {
		t.Fatalf("expected created board template")
	}
	columns, ok := boardRepo.createdTemplate.Structure[templateColumnsKey].([]interface{})
	if !ok || len(columns) != 1 {
		t.Fatalf("expected.oneColumn actual=%v", boardRepo.createdTemplate.Structure[templateColumnsKey])
	}
	boardRepo.template = template
	createdBoard, err := uc.CreateBoardFromTemplate(context.Background(), CreateBoardFromTemplateInput{
		ProjectID:  projectID,
		UserID:     userID,
		TemplateID: template.ID,
	})
	if err != nil {
		t.Fatalf("expected.error=nil actual.error=%v", err)
	}
	if createdBoard == nil {
		t.Fatalf("expected created board")
	}
	if len(columnRepo.createdColumns) != 1 {
		t.Fatalf("expected.createdColumns=1 actual=%d", len(columnRepo.createdColumns))
	}
	if len(taskRepo.createdTasks) != 1 {
		t.Fatalf("expected.createdTasks=1 actual=%d", len(taskRepo.createdTasks))
	}
}

func TestProjectTemplatePreservesBoardsColumnsAndTasks(t *testing.T) {
	t.Parallel()

	projectID := uuid.New()
	boardID := uuid.New()
	columnID := uuid.New()
	userID := uuid.New()
	projectRepo := &nestedProjectRepoMock{
		project: &domain.Project{ID: projectID, UserID: userID, Title: "Platform", BoardStyle: map[string]interface{}{"theme": "default"}},
	}
	boardRepo := &nestedBoardRepoMock{
		boards: []*domain.Board{{ID: boardID, ProjectID: projectID, UserID: userID, Title: "Delivery", Status: map[string]interface{}{"type": "kanban"}}},
	}
	columnRepo := &nestedColumnRepoMock{
		columnsByBoard: map[uuid.UUID][]*domain.Column{
			boardID: {
				{ID: columnID, BoardID: boardID, Title: "Backlog", Color: map[string]interface{}{"hex": "#94A3B8"}, Position: map[string]int{"default": 1}},
			},
		},
	}
	taskRepo := &nestedTaskRepoMock{
		tasksByBoard: map[uuid.UUID][]*domain.Task{
			boardID: {
				{ID: uuid.New(), BoardID: boardID, ColumnID: &columnID, Title: "Seed backlog", Status: map[string]interface{}{"done": false}},
			},
		},
	}
	uc := NewProjectUseCase(projectRepo, nil, boardRepo, columnRepo, taskRepo, nil, nil)

	template, err := uc.CreateTemplateFromProject(context.Background(), CreateProjectTemplateInput{
		ProjectID: projectID,
		UserID:    userID,
		Name:      "Platform template",
	})
	if err != nil {
		t.Fatalf("expected.error=nil actual.error=%v", err)
	}
	if template == nil || projectRepo.createdTemplate == nil {
		t.Fatalf("expected created project template")
	}
	boards, ok := projectRepo.createdTemplate.Structure[templateBoardsKey].([]interface{})
	if !ok || len(boards) != 1 {
		t.Fatalf("expected.oneBoard actual=%v", projectRepo.createdTemplate.Structure[templateBoardsKey])
	}
	projectRepo.template = template
	createdProject, err := uc.CreateProject(context.Background(), CreateProjectInput{
		UserID:     userID,
		Title:      "",
		TemplateID: &template.ID,
	})
	if err != nil {
		t.Fatalf("expected.error=nil actual.error=%v", err)
	}
	if createdProject == nil {
		t.Fatalf("expected created project")
	}
	if len(boardRepo.createdBoards) != 1 {
		t.Fatalf("expected.createdBoards=1 actual=%d", len(boardRepo.createdBoards))
	}
	if len(columnRepo.createdColumns) != 1 {
		t.Fatalf("expected.createdColumns=1 actual=%d", len(columnRepo.createdColumns))
	}
	if len(taskRepo.createdTasks) != 1 {
		t.Fatalf("expected.createdTasks=1 actual=%d", len(taskRepo.createdTasks))
	}
}

func cloneBoard(board *domain.Board) *domain.Board {
	if board == nil {
		return nil
	}
	copyBoard := *board
	copyBoard.Status = cloneJSONMap(board.Status)
	copyBoard.BoardStyle = cloneJSONMap(board.BoardStyle)
	copyBoard.PersonalStyle = cloneJSONMap(board.PersonalStyle)
	return &copyBoard
}

func cloneColumn(column *domain.Column) *domain.Column {
	if column == nil {
		return nil
	}
	copyColumn := *column
	copyColumn.Color = cloneJSONMap(column.Color)
	copyColumn.Status = cloneJSONMap(column.Status)
	copyColumn.VisibleForRoles = append([]string(nil), column.VisibleForRoles...)
	copyColumn.Position = make(map[string]int, len(column.Position))
	for key, value := range column.Position {
		copyColumn.Position[key] = value
	}
	return &copyColumn
}

func cloneTask(task *domain.Task) *domain.Task {
	if task == nil {
		return nil
	}
	copyTask := *task
	copyTask.Status = cloneJSONMap(task.Status)
	copyTask.VisibleForRoles = append([]string(nil), task.VisibleForRoles...)
	copyTask.Assignees = append([]string(nil), task.Assignees...)
	copyTask.AssigneesImg = append([]string(nil), task.AssigneesImg...)
	copyTask.Reviewers = append([]string(nil), task.Reviewers...)
	copyTask.Links = append([]string(nil), task.Links...)
	copyTask.Sprint = cloneJSONMap(task.Sprint)
	copyTask.Style = cloneJSONMap(task.Style)
	return &copyTask
}
