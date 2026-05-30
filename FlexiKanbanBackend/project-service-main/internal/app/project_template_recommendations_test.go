package app

import (
	"context"
	"testing"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
)

type projectTemplateRepoMock struct {
	project             *domain.Project
	templates           []*domain.ProjectTemplate
	createdTemplate     *domain.ProjectTemplate
	getProjectByIDCalls int
}

func (m *projectTemplateRepoMock) Create(context.Context, *domain.Project) error {
	return nil
}

func (m *projectTemplateRepoMock) Update(context.Context, *domain.ProjectUpdate) error {
	return nil
}

func (m *projectTemplateRepoMock) Delete(context.Context, uuid.UUID, uuid.UUID) error {
	return nil
}

func (m *projectTemplateRepoMock) GetByID(context.Context, uuid.UUID, uuid.UUID) (*domain.Project, error) {
	m.getProjectByIDCalls++
	return m.project, nil
}

func (m *projectTemplateRepoMock) GetByIDs(context.Context, []uuid.UUID, uuid.UUID) ([]*domain.Project, error) {
	return nil, nil
}

func (m *projectTemplateRepoMock) ListByUser(context.Context, uuid.UUID) ([]*domain.Project, error) {
	return nil, nil
}

func (m *projectTemplateRepoMock) CountByUser(context.Context, uuid.UUID) (int, error) {
	return 0, nil
}

func (m *projectTemplateRepoMock) Reorder(context.Context, uuid.UUID, []uuid.UUID) error {
	return nil
}

func (m *projectTemplateRepoMock) CreateTemplate(_ context.Context, template *domain.ProjectTemplate) error {
	m.createdTemplate = template
	return nil
}

func (m *projectTemplateRepoMock) GetTemplateByID(context.Context, uuid.UUID, uuid.UUID) (*domain.ProjectTemplate, error) {
	return nil, nil
}

func (m *projectTemplateRepoMock) ListTemplates(context.Context, uuid.UUID) ([]*domain.ProjectTemplate, error) {
	return m.templates, nil
}

func (m *projectTemplateRepoMock) DeleteTemplate(context.Context, uuid.UUID, uuid.UUID) error {
	return nil
}

func (m *projectTemplateRepoMock) AddFile(context.Context, *domain.ProjectFile, uuid.UUID) error {
	return nil
}

func (m *projectTemplateRepoMock) GetFileByID(context.Context, uuid.UUID, uuid.UUID) (*domain.ProjectFile, error) {
	return nil, nil
}

func (m *projectTemplateRepoMock) ListFiles(context.Context, uuid.UUID, uuid.UUID) ([]*domain.ProjectFile, error) {
	return nil, nil
}

func (m *projectTemplateRepoMock) CountFiles(context.Context, uuid.UUID, uuid.UUID) (int, error) {
	return 0, nil
}

func (m *projectTemplateRepoMock) DeleteFile(context.Context, uuid.UUID, uuid.UUID) error {
	return nil
}

func (m *projectTemplateRepoMock) UpdateAvatar(context.Context, uuid.UUID, uuid.UUID, string, string, *string, bool) error {
	return nil
}

func (m *projectTemplateRepoMock) ClearAvatar(context.Context, uuid.UUID, uuid.UUID) error {
	return nil
}

type architectureRepoMock struct {
	entries []*domain.ArchitectureEntry
}

type projectFeatureStoreMock struct {
	features         map[string]interface{}
	refreshCalls     int
	lastRefreshedID  uuid.UUID
	listCalls        int
	refreshProjectFn func(context.Context, uuid.UUID) error
}

func (m *projectFeatureStoreMock) RefreshProjectFeatures(ctx context.Context, projectID uuid.UUID) error {
	m.refreshCalls++
	m.lastRefreshedID = projectID
	if m.refreshProjectFn != nil {
		return m.refreshProjectFn(ctx, projectID)
	}
	return nil
}

func (m *projectFeatureStoreMock) ListProjectFeatures(context.Context, uuid.UUID) (map[string]interface{}, error) {
	m.listCalls++
	if len(m.features) == 0 {
		return map[string]interface{}{}, nil
	}
	out := make(map[string]interface{}, len(m.features))
	for key, value := range m.features {
		out[key] = value
	}
	return out, nil
}

func (m *architectureRepoMock) ListLayers(context.Context) ([]*domain.ArchitectureLayer, error) {
	return nil, nil
}

func (m *architectureRepoMock) GetLayerByID(context.Context, uuid.UUID) (*domain.ArchitectureLayer, error) {
	return nil, nil
}

func (m *architectureRepoMock) CreateLayer(context.Context, *domain.ArchitectureLayer) error {
	return nil
}

func (m *architectureRepoMock) UpdateLayer(context.Context, *domain.ArchitectureLayerUpdate) error {
	return nil
}

func (m *architectureRepoMock) DeleteLayer(context.Context, uuid.UUID) error {
	return nil
}

func (m *architectureRepoMock) ListProjectEntries(context.Context, uuid.UUID, uuid.UUID, *uuid.UUID, *uuid.UUID, string) ([]*domain.ArchitectureEntry, error) {
	return m.entries, nil
}

func (m *architectureRepoMock) GetProjectEntryByID(context.Context, uuid.UUID, uuid.UUID, uuid.UUID) (*domain.ArchitectureEntry, error) {
	return nil, nil
}

func (m *architectureRepoMock) CreateTaskEntry(context.Context, *domain.ArchitectureEntry, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID) error {
	return nil
}

func (m *architectureRepoMock) UpdateProjectEntry(context.Context, *domain.ArchitectureEntryUpdate, uuid.UUID, uuid.UUID) error {
	return nil
}

func (m *architectureRepoMock) DeleteProjectEntry(context.Context, uuid.UUID, uuid.UUID, uuid.UUID) error {
	return nil
}

func TestCreateProjectTemplateFromProjectIncludesArchitectureSignals(t *testing.T) {
	t.Parallel()

	projectID := uuid.New()
	userID := uuid.New()
	repo := &projectTemplateRepoMock{
		project: &domain.Project{
			ID:     projectID,
			UserID: userID,
			Title:  "Payments",
			Status: map[string]interface{}{"state": "active"},
		},
	}
	archRepo := &architectureRepoMock{
		entries: []*domain.ArchitectureEntry{
			{
				ID:         uuid.New(),
				SourceType: domain.ArchitectureSourceTypeTaskDesc,
				Layer: &domain.ArchitectureLayer{
					ID:    uuid.New(),
					Title: "Backend",
				},
			},
			{
				ID:         uuid.New(),
				SourceType: domain.ArchitectureSourceTypeTaskComment,
				Layer: &domain.ArchitectureLayer{
					ID:    uuid.New(),
					Title: "Security",
				},
			},
		},
	}
	uc := NewProjectUseCase(repo, archRepo, nil, nil, nil, nil, nil)

	template, err := uc.CreateTemplateFromProject(context.Background(), CreateProjectTemplateInput{
		ProjectID: projectID,
		UserID:    userID,
		Name:      "Architecture aware",
	})
	if err != nil {
		t.Fatalf("expected.error=nil actual.error=%v", err)
	}
	if template == nil || repo.createdTemplate == nil {
		t.Fatalf("expected.createdTemplate to be captured")
	}

	layers := extractStringListSignal(repo.createdTemplate.Structure["architecture_layers"])
	if len(layers) != 2 || layers[0] != "backend" || layers[1] != "security" {
		t.Fatalf("expected.architectureLayers=[backend security] actual=%v", layers)
	}
	sourceTypes := extractStringListSignal(repo.createdTemplate.Structure["architecture_source_types"])
	if len(sourceTypes) != 2 || sourceTypes[0] != "task_comment" || sourceTypes[1] != "task_description" {
		t.Fatalf("expected.sourceTypes=[task_comment task_description] actual=%v", sourceTypes)
	}
}

func TestListRecommendedTemplatesRanksByArchitectureMatch(t *testing.T) {
	t.Parallel()

	projectID := uuid.New()
	userID := uuid.New()
	repo := &projectTemplateRepoMock{
		project: &domain.Project{
			ID:     projectID,
			UserID: userID,
			Title:  "Payments",
		},
		templates: []*domain.ProjectTemplate{
			{
				ID:   uuid.New(),
				Name: "Security template",
				Structure: map[string]interface{}{
					"architecture_layers":       []string{"security", "backend"},
					"architecture_source_types": []string{"task_description"},
				},
			},
			{
				ID:   uuid.New(),
				Name: "Marketing template",
				Structure: map[string]interface{}{
					"architecture_layers": []string{"analytics"},
				},
			},
		},
	}
	archRepo := &architectureRepoMock{
		entries: []*domain.ArchitectureEntry{
			{
				ID:         uuid.New(),
				SourceType: domain.ArchitectureSourceTypeTaskDesc,
				Layer: &domain.ArchitectureLayer{
					ID:    uuid.New(),
					Title: "Backend",
				},
			},
			{
				ID:         uuid.New(),
				SourceType: domain.ArchitectureSourceTypeTaskComment,
				Layer: &domain.ArchitectureLayer{
					ID:    uuid.New(),
					Title: "Security",
				},
			},
		},
	}
	uc := NewProjectUseCase(repo, archRepo, nil, nil, nil, nil, nil)

	recommended, err := uc.ListRecommendedTemplates(context.Background(), projectID, userID, 0)
	if err != nil {
		t.Fatalf("expected.error=nil actual.error=%v", err)
	}
	if len(recommended) != 2 {
		t.Fatalf("expected.count=2 actual=%d", len(recommended))
	}
	if recommended[0].Template == nil || recommended[0].Template.Name != "Security template" {
		t.Fatalf("expected.first=Security template actual=%+v", recommended[0].Template)
	}
	if recommended[0].Score <= recommended[1].Score {
		t.Fatalf("expected.first.score>%d actual.first=%d", recommended[1].Score, recommended[0].Score)
	}
	if len(recommended[0].MatchedArchitectureLayers) != 2 {
		t.Fatalf("expected.matchedLayers=2 actual=%v", recommended[0].MatchedArchitectureLayers)
	}
}

func TestListRecommendedTemplatesUsesFeatureStoreSignals(t *testing.T) {
	t.Parallel()

	projectID := uuid.New()
	userID := uuid.New()
	repo := &projectTemplateRepoMock{
		project: &domain.Project{
			ID:     projectID,
			UserID: userID,
			Title:  "Warehouse migration",
		},
		templates: []*domain.ProjectTemplate{
			{
				ID:   uuid.New(),
				Name: "DWH template",
				Structure: map[string]interface{}{
					"architecture_layers": []string{"dwh", "analytics"},
				},
			},
			{
				ID:   uuid.New(),
				Name: "Frontend template",
				Structure: map[string]interface{}{
					"architecture_layers": []string{"frontend"},
				},
			},
		},
	}
	featureStore := &projectFeatureStoreMock{
		features: map[string]interface{}{
			domain.ProjectFeatureArchitectureLayers:   []string{"dwh", "analytics"},
			domain.ProjectFeatureDerivedDomainSignals: []string{"integration"},
		},
	}
	uc := NewProjectUseCase(repo, nil, nil, nil, nil, nil, nil)
	uc.SetFeatureStore(featureStore)

	recommended, err := uc.ListRecommendedTemplates(context.Background(), projectID, userID, 0)
	if err != nil {
		t.Fatalf("expected.error=nil actual.error=%v", err)
	}
	if len(recommended) != 2 {
		t.Fatalf("expected.count=2 actual=%d", len(recommended))
	}
	if recommended[0].Template == nil || recommended[0].Template.Name != "DWH template" {
		t.Fatalf("expected.first=DWH template actual=%+v", recommended[0].Template)
	}
	if featureStore.listCalls == 0 {
		t.Fatalf("expected.featureStoreListCalls>0")
	}
	if featureStore.refreshCalls != 0 {
		t.Fatalf("expected.refreshCalls=0 actual=%d", featureStore.refreshCalls)
	}
	if len(recommended[0].ProjectArchitectureLayers) < 2 {
		t.Fatalf("expected.projectArchitectureLayers to include feature signals actual=%v", recommended[0].ProjectArchitectureLayers)
	}
}

func TestListRecommendedTemplatesFromDraftDoesNotRequireExistingProject(t *testing.T) {
	t.Parallel()

	userID := uuid.New()
	repo := &projectTemplateRepoMock{
		templates: []*domain.ProjectTemplate{
			{
				ID:   uuid.New(),
				Name: "DWH template",
				Structure: map[string]interface{}{
					"architecture_layers":       []string{"dwh", "analytics"},
					"architecture_source_types": []string{"etl", "elt"},
					"status": map[string]interface{}{
						"domain_profile": "dwh",
						"workflow":       "dwh_pipeline",
					},
				},
				Description: ptrStringProjectTemplateTest("Warehouse delivery and marts"),
			},
			{
				ID:   uuid.New(),
				Name: "Frontend template",
				Structure: map[string]interface{}{
					"architecture_layers": []string{"frontend"},
					"status": map[string]interface{}{
						"domain_profile": "ui",
					},
				},
				Description: ptrStringProjectTemplateTest("UI implementation work"),
			},
		},
	}
	uc := NewProjectUseCase(repo, nil, nil, nil, nil, nil, nil)

	title := "DWH warehouse migration"
	comment := "Need ETL pipelines and marts"
	limit := 5
	recommended, err := uc.ListRecommendedTemplatesFromDraft(context.Background(), RecommendProjectTemplatesInput{
		UserID:                  userID,
		Title:                   &title,
		Comment:                 &comment,
		Status:                  map[string]interface{}{"domain_profile": "dwh", "workflow_profile": "dwh_pipeline"},
		ArchitectureLayers:      []string{"dwh", "analytics"},
		ArchitectureSourceTypes: []string{"etl"},
		Limit:                   limit,
	})
	if err != nil {
		t.Fatalf("expected.error=nil actual.error=%v", err)
	}
	if repo.getProjectByIDCalls != 0 {
		t.Fatalf("expected.getProjectByIDCalls=0 actual=%d", repo.getProjectByIDCalls)
	}
	if len(recommended) != 2 {
		t.Fatalf("expected.count=2 actual=%d", len(recommended))
	}
	if recommended[0].Template == nil || recommended[0].Template.Name != "DWH template" {
		t.Fatalf("expected.first=DWH template actual=%+v", recommended[0].Template)
	}
	if recommended[0].Score <= recommended[1].Score {
		t.Fatalf("expected.first.score>%d actual.first=%d", recommended[1].Score, recommended[0].Score)
	}
}

func ptrStringProjectTemplateTest(value string) *string {
	return &value
}
