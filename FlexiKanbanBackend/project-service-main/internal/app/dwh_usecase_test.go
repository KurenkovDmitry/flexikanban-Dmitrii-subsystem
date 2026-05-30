package app

import (
	"context"
	"testing"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
)

type dwhProjectRepoMock struct {
	project *domain.Project
	updated *domain.ProjectUpdate
}

func (m *dwhProjectRepoMock) Create(context.Context, *domain.Project) error { return nil }

func (m *dwhProjectRepoMock) Update(_ context.Context, update *domain.ProjectUpdate) error {
	m.updated = update
	if m.project != nil && update != nil && update.Status != nil {
		m.project.Status = *update.Status
	}
	return nil
}

func (m *dwhProjectRepoMock) Delete(context.Context, uuid.UUID, uuid.UUID) error { return nil }

func (m *dwhProjectRepoMock) GetByID(context.Context, uuid.UUID, uuid.UUID) (*domain.Project, error) {
	return m.project, nil
}

func (m *dwhProjectRepoMock) GetByIDs(context.Context, []uuid.UUID, uuid.UUID) ([]*domain.Project, error) {
	return nil, nil
}

func (m *dwhProjectRepoMock) ListByUser(context.Context, uuid.UUID) ([]*domain.Project, error) {
	return nil, nil
}

func (m *dwhProjectRepoMock) CountByUser(context.Context, uuid.UUID) (int, error) { return 0, nil }

func (m *dwhProjectRepoMock) Reorder(context.Context, uuid.UUID, []uuid.UUID) error { return nil }

func (m *dwhProjectRepoMock) CreateTemplate(context.Context, *domain.ProjectTemplate) error {
	return nil
}

func (m *dwhProjectRepoMock) GetTemplateByID(context.Context, uuid.UUID, uuid.UUID) (*domain.ProjectTemplate, error) {
	return nil, nil
}

func (m *dwhProjectRepoMock) ListTemplates(context.Context, uuid.UUID) ([]*domain.ProjectTemplate, error) {
	return nil, nil
}

func (m *dwhProjectRepoMock) DeleteTemplate(context.Context, uuid.UUID, uuid.UUID) error { return nil }

func (m *dwhProjectRepoMock) AddFile(context.Context, *domain.ProjectFile, uuid.UUID) error {
	return nil
}

func (m *dwhProjectRepoMock) GetFileByID(context.Context, uuid.UUID, uuid.UUID) (*domain.ProjectFile, error) {
	return nil, nil
}

func (m *dwhProjectRepoMock) ListFiles(context.Context, uuid.UUID, uuid.UUID) ([]*domain.ProjectFile, error) {
	return nil, nil
}

func (m *dwhProjectRepoMock) CountFiles(context.Context, uuid.UUID, uuid.UUID) (int, error) {
	return 0, nil
}

func (m *dwhProjectRepoMock) DeleteFile(context.Context, uuid.UUID, uuid.UUID) error { return nil }

func (m *dwhProjectRepoMock) UpdateAvatar(context.Context, uuid.UUID, uuid.UUID, string, string, *string, bool) error {
	return nil
}

func (m *dwhProjectRepoMock) ClearAvatar(context.Context, uuid.UUID, uuid.UUID) error { return nil }

type dwhBoardRepoMock struct {
	boards []*domain.Board
}

func (m *dwhBoardRepoMock) CreateBoard(_ context.Context, board *domain.Board) error {
	m.boards = append(m.boards, board)
	return nil
}

func (m *dwhBoardRepoMock) UpdateBoard(_ context.Context, update *domain.BoardUpdate) error {
	for _, board := range m.boards {
		if board == nil || board.ID != update.ID {
			continue
		}
		if update.Status != nil {
			if board.Status == nil {
				board.Status = map[string]interface{}{}
			}
			for key, value := range *update.Status {
				board.Status[key] = value
			}
		}
		return nil
	}
	return nil
}

func (m *dwhBoardRepoMock) DeleteBoard(context.Context, uuid.UUID, uuid.UUID, uuid.UUID) error {
	return nil
}

func (m *dwhBoardRepoMock) GetBoardByID(context.Context, uuid.UUID, uuid.UUID, uuid.UUID) (*domain.Board, error) {
	for _, board := range m.boards {
		if board != nil {
			return board, nil
		}
	}
	return nil, nil
}

func (m *dwhBoardRepoMock) ListBoardsByProject(context.Context, uuid.UUID, uuid.UUID) ([]*domain.Board, error) {
	return append([]*domain.Board(nil), m.boards...), nil
}

func (m *dwhBoardRepoMock) ReorderBoards(context.Context, uuid.UUID, uuid.UUID, []uuid.UUID) error {
	return nil
}

func (m *dwhBoardRepoMock) AddBoardFile(context.Context, *domain.BoardFile, uuid.UUID) error {
	return nil
}

func (m *dwhBoardRepoMock) GetBoardFileByID(context.Context, uuid.UUID, uuid.UUID) (*domain.BoardFile, error) {
	return nil, nil
}

func (m *dwhBoardRepoMock) ListBoardFiles(context.Context, uuid.UUID, uuid.UUID) ([]*domain.BoardFile, error) {
	return nil, nil
}

func (m *dwhBoardRepoMock) CountBoardFiles(context.Context, uuid.UUID, uuid.UUID) (int, error) {
	return 0, nil
}

func (m *dwhBoardRepoMock) DeleteBoardFile(context.Context, uuid.UUID, uuid.UUID) error { return nil }

func (m *dwhBoardRepoMock) CreateTemplate(context.Context, *domain.BoardTemplate) error { return nil }

func (m *dwhBoardRepoMock) GetTemplateByID(context.Context, uuid.UUID, uuid.UUID) (*domain.BoardTemplate, error) {
	return nil, nil
}

func (m *dwhBoardRepoMock) ListTemplates(context.Context, uuid.UUID) ([]*domain.BoardTemplate, error) {
	return nil, nil
}

func (m *dwhBoardRepoMock) DeleteTemplate(context.Context, uuid.UUID, uuid.UUID) error { return nil }

type dwhColumnRepoMock struct {
	columnsByBoard map[uuid.UUID][]*domain.Column
}

func (m *dwhColumnRepoMock) CreateColumn(_ context.Context, column *domain.Column, _ uuid.UUID, _ uuid.UUID, _ string) error {
	if m.columnsByBoard == nil {
		m.columnsByBoard = make(map[uuid.UUID][]*domain.Column)
	}
	m.columnsByBoard[column.BoardID] = append(m.columnsByBoard[column.BoardID], column)
	return nil
}

func (m *dwhColumnRepoMock) UpdateColumn(_ context.Context, update *domain.ColumnUpdate) error {
	for _, columns := range m.columnsByBoard {
		for _, column := range columns {
			if column == nil || column.ID != update.ID {
				continue
			}
			if update.Status != nil {
				if column.Status == nil {
					column.Status = map[string]interface{}{}
				}
				for key, value := range *update.Status {
					column.Status[key] = value
				}
			}
			return nil
		}
	}
	return nil
}

func (m *dwhColumnRepoMock) DeleteColumn(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID) error {
	return nil
}

func (m *dwhColumnRepoMock) GetColumnByID(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID) (*domain.Column, error) {
	for _, columns := range m.columnsByBoard {
		for _, column := range columns {
			if column != nil {
				return column, nil
			}
		}
	}
	return nil, nil
}

func (m *dwhColumnRepoMock) ListColumnsByBoard(_ context.Context, boardID uuid.UUID, _ uuid.UUID, _ uuid.UUID, _ string) ([]*domain.Column, error) {
	return append([]*domain.Column(nil), m.columnsByBoard[boardID]...), nil
}

func (m *dwhColumnRepoMock) ReorderColumns(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, string, []uuid.UUID) error {
	return nil
}

func (m *dwhColumnRepoMock) CreateColumnTemplate(context.Context, *domain.ColumnTemplate) error {
	return nil
}

func (m *dwhColumnRepoMock) GetColumnTemplateByID(context.Context, uuid.UUID, uuid.UUID) (*domain.ColumnTemplate, error) {
	return nil, nil
}

func (m *dwhColumnRepoMock) ListColumnTemplates(context.Context, uuid.UUID) ([]*domain.ColumnTemplate, error) {
	return nil, nil
}

func (m *dwhColumnRepoMock) DeleteColumnTemplate(context.Context, uuid.UUID, uuid.UUID) error {
	return nil
}

func TestDWHUseCaseGetInsightsBuildsProfileAndHints(t *testing.T) {
	t.Parallel()

	projectID := uuid.New()
	userID := uuid.New()
	boardID := uuid.New()

	projectRepo := &dwhProjectRepoMock{
		project: &domain.Project{
			ID:     projectID,
			UserID: userID,
			Title:  "Warehouse migration",
			Status: map[string]interface{}{"state": "active"},
		},
	}
	boardRepo := &dwhBoardRepoMock{
		boards: []*domain.Board{
			{
				ID:        boardID,
				ProjectID: projectID,
				UserID:    userID,
				Title:     "DWH Sources & Contracts",
				Status: map[string]interface{}{
					"type":      "kanban",
					"workflow":  dwhWorkflowProfile,
					"dwh_stage": "sources_contracts",
				},
			},
		},
	}
	columnRepo := &dwhColumnRepoMock{
		columnsByBoard: map[uuid.UUID][]*domain.Column{
			boardID: {
				{ID: uuid.New(), BoardID: boardID, Title: "Backlog", Color: map[string]interface{}{"background": "#f3f4f6"}, Status: map[string]interface{}{"dwh_phase": "backlog", "is_backlog": true}},
				{ID: uuid.New(), BoardID: boardID, Title: "Discovery", Color: map[string]interface{}{"background": "#dbeafe"}, Status: map[string]interface{}{"dwh_phase": "discovery"}},
			},
		},
	}
	featureStore := &projectFeatureStoreMock{
		features: map[string]interface{}{
			domain.ProjectFeatureArchitectureLayers:   []string{"dwh", "analytics"},
			domain.ProjectFeatureDerivedDomainSignals: []string{"dwh"},
			domain.ProjectFeatureBoardCount:           1,
			domain.ProjectFeatureTaskCount:            7,
			domain.ProjectFeatureOpenTaskCount:        7,
			domain.ProjectFeatureDoneTaskCount:        0,
			domain.ProjectFeatureMemberCount:          1,
		},
	}

	boardUC := NewBoardUseCase(boardRepo, nil)
	boardUC.SetFeatureStore(featureStore)
	columnUC := NewColumnUseCase(columnRepo)
	columnUC.SetBoardRepository(boardRepo)
	columnUC.SetFeatureStore(featureStore)
	uc := NewDWHUseCase(projectRepo, boardRepo, columnRepo, featureStore, boardUC, columnUC)

	insight, err := uc.GetInsights(context.Background(), projectID, userID)
	if err != nil {
		t.Fatalf("expected.error=nil actual=%v", err)
	}
	if insight == nil || !insight.Detected {
		t.Fatalf("expected.detected=true actual=%+v", insight)
	}
	if insight.WorkflowCoverage != 20 {
		t.Fatalf("expected.coverage=20 actual=%d", insight.WorkflowCoverage)
	}
	if !containsStringSignal(insight.MissingWorkflowStages, "quality_observability") {
		t.Fatalf("expected.missingStages to contain quality_observability actual=%v", insight.MissingWorkflowStages)
	}
	if len(insight.QualityHints) == 0 {
		t.Fatalf("expected.qualityHints>0")
	}
	foundIncomplete := false
	for _, hint := range insight.QualityHints {
		if hint != nil && hint.Code == "dwh_workflow_incomplete" {
			foundIncomplete = true
			break
		}
	}
	if !foundIncomplete {
		t.Fatalf("expected dwh_workflow_incomplete hint, actual=%+v", insight.QualityHints)
	}
}

func TestDWHUseCaseBootstrapWorkflowCreatesAndReusesBlueprint(t *testing.T) {
	t.Parallel()

	projectID := uuid.New()
	userID := uuid.New()

	projectRepo := &dwhProjectRepoMock{
		project: &domain.Project{
			ID:     projectID,
			UserID: userID,
			Title:  "Warehouse migration",
			Status: map[string]interface{}{"state": "active"},
		},
	}
	boardRepo := &dwhBoardRepoMock{}
	columnRepo := &dwhColumnRepoMock{columnsByBoard: make(map[uuid.UUID][]*domain.Column)}
	featureStore := &projectFeatureStoreMock{
		features: map[string]interface{}{
			domain.ProjectFeatureArchitectureLayers:   []string{"dwh", "analytics"},
			domain.ProjectFeatureDerivedDomainSignals: []string{"dwh"},
		},
	}

	boardUC := NewBoardUseCase(boardRepo, nil)
	boardUC.SetFeatureStore(featureStore)
	columnUC := NewColumnUseCase(columnRepo)
	columnUC.SetBoardRepository(boardRepo)
	columnUC.SetFeatureStore(featureStore)
	uc := NewDWHUseCase(projectRepo, boardRepo, columnRepo, featureStore, boardUC, columnUC)

	result, err := uc.BootstrapWorkflow(context.Background(), DWHBootstrapInput{
		ProjectID: projectID,
		UserID:    userID,
	})
	if err != nil {
		t.Fatalf("expected.error=nil actual=%v", err)
	}
	if len(result.CreatedBoards) != len(dwhWorkflowBlueprints) {
		t.Fatalf("expected.createdBoards=%d actual=%d", len(dwhWorkflowBlueprints), len(result.CreatedBoards))
	}
	expectedColumns := 0
	for _, blueprint := range dwhWorkflowBlueprints {
		expectedColumns += len(blueprint.Columns)
	}
	if len(result.CreatedColumns) != expectedColumns {
		t.Fatalf("expected.createdColumns=%d actual=%d", expectedColumns, len(result.CreatedColumns))
	}
	if projectRepo.updated == nil || projectRepo.updated.Status == nil {
		t.Fatalf("expected.projectStatusUpdate to be captured")
	}
	if workflow := (*projectRepo.updated.Status)["workflow_profile"]; workflow != dwhWorkflowProfile {
		t.Fatalf("expected.workflow_profile=%s actual=%v", dwhWorkflowProfile, workflow)
	}

	second, err := uc.BootstrapWorkflow(context.Background(), DWHBootstrapInput{
		ProjectID: projectID,
		UserID:    userID,
	})
	if err != nil {
		t.Fatalf("expected.second.error=nil actual=%v", err)
	}
	if len(second.CreatedBoards) != 0 {
		t.Fatalf("expected.second.createdBoards=0 actual=%d", len(second.CreatedBoards))
	}
	if len(second.CreatedColumns) != 0 {
		t.Fatalf("expected.second.createdColumns=0 actual=%d", len(second.CreatedColumns))
	}
	if len(second.ReusedBoards) != len(dwhWorkflowBlueprints) {
		t.Fatalf("expected.second.reusedBoards=%d actual=%d", len(dwhWorkflowBlueprints), len(second.ReusedBoards))
	}
}
