package app

import (
	"context"
	"testing"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
)

type projectDeleteRepoMock struct {
	lastProjectID uuid.UUID
	lastUserID    uuid.UUID
	err           error
}

func (m *projectDeleteRepoMock) Create(context.Context, *domain.Project) error {
	return nil
}

func (m *projectDeleteRepoMock) Update(context.Context, *domain.ProjectUpdate) error {
	return nil
}

func (m *projectDeleteRepoMock) Delete(_ context.Context, id uuid.UUID, userID uuid.UUID) error {
	m.lastProjectID = id
	m.lastUserID = userID
	return m.err
}

func (m *projectDeleteRepoMock) GetByID(context.Context, uuid.UUID, uuid.UUID) (*domain.Project, error) {
	return nil, nil
}

func (m *projectDeleteRepoMock) GetByIDs(context.Context, []uuid.UUID, uuid.UUID) ([]*domain.Project, error) {
	return nil, nil
}

func (m *projectDeleteRepoMock) ListByUser(context.Context, uuid.UUID) ([]*domain.Project, error) {
	return nil, nil
}

func (m *projectDeleteRepoMock) CountByUser(context.Context, uuid.UUID) (int, error) {
	return 0, nil
}

func (m *projectDeleteRepoMock) Reorder(context.Context, uuid.UUID, []uuid.UUID) error {
	return nil
}

func (m *projectDeleteRepoMock) CreateTemplate(context.Context, *domain.ProjectTemplate) error {
	return nil
}

func (m *projectDeleteRepoMock) GetTemplateByID(context.Context, uuid.UUID, uuid.UUID) (*domain.ProjectTemplate, error) {
	return nil, nil
}

func (m *projectDeleteRepoMock) ListTemplates(context.Context, uuid.UUID) ([]*domain.ProjectTemplate, error) {
	return nil, nil
}

func (m *projectDeleteRepoMock) DeleteTemplate(context.Context, uuid.UUID, uuid.UUID) error {
	return nil
}

func (m *projectDeleteRepoMock) AddFile(context.Context, *domain.ProjectFile, uuid.UUID) error {
	return nil
}

func (m *projectDeleteRepoMock) GetFileByID(context.Context, uuid.UUID, uuid.UUID) (*domain.ProjectFile, error) {
	return nil, nil
}

func (m *projectDeleteRepoMock) ListFiles(context.Context, uuid.UUID, uuid.UUID) ([]*domain.ProjectFile, error) {
	return nil, nil
}

func (m *projectDeleteRepoMock) CountFiles(context.Context, uuid.UUID, uuid.UUID) (int, error) {
	return 0, nil
}

func (m *projectDeleteRepoMock) DeleteFile(context.Context, uuid.UUID, uuid.UUID) error {
	return nil
}

func (m *projectDeleteRepoMock) UpdateAvatar(context.Context, uuid.UUID, uuid.UUID, string, string, *string, bool) error {
	return nil
}

func (m *projectDeleteRepoMock) ClearAvatar(context.Context, uuid.UUID, uuid.UUID) error {
	return nil
}

type projectCacheMock struct {
	lastUserID uuid.UUID
	lastIDs    []uuid.UUID
}

type projectFeatureStoreSyncMock struct {
	refreshCalls   int
	lastProjectID  uuid.UUID
	refreshCallErr error
}

func (m *projectFeatureStoreSyncMock) RefreshProjectFeatures(_ context.Context, projectID uuid.UUID) error {
	m.refreshCalls++
	m.lastProjectID = projectID
	return m.refreshCallErr
}

func (m *projectFeatureStoreSyncMock) ListProjectFeatures(context.Context, uuid.UUID) (map[string]interface{}, error) {
	return nil, nil
}

func (m *projectCacheMock) GetMany(context.Context, uuid.UUID, []uuid.UUID) (map[uuid.UUID]*domain.Project, error) {
	return nil, nil
}

func (m *projectCacheMock) SetMany(context.Context, uuid.UUID, []*domain.Project) error {
	return nil
}

func (m *projectCacheMock) Invalidate(_ context.Context, userID uuid.UUID, ids []uuid.UUID) error {
	m.lastUserID = userID
	m.lastIDs = append([]uuid.UUID(nil), ids...)
	return nil
}

func TestProjectUseCaseDeleteProjectInvalidatesOnlyCallerCache(t *testing.T) {
	t.Parallel()

	projectID := uuid.New()
	userID := uuid.New()
	repo := &projectDeleteRepoMock{}
	cache := &projectCacheMock{}
	uc := NewProjectUseCase(repo, nil, nil, nil, nil, nil, cache)
	featureStore := &projectFeatureStoreSyncMock{}
	uc.SetFeatureStore(featureStore)

	if err := uc.DeleteProject(context.Background(), projectID, userID); err != nil {
		t.Fatalf("expected.error=nil actual.error=%v", err)
	}

	if repo.lastProjectID != projectID {
		t.Fatalf("expected.projectID=%s actual=%s", projectID, repo.lastProjectID)
	}
	if repo.lastUserID != userID {
		t.Fatalf("expected.userID=%s actual=%s", userID, repo.lastUserID)
	}
	if cache.lastUserID != userID {
		t.Fatalf("expected.cacheUserID=%s actual=%s", userID, cache.lastUserID)
	}
	if len(cache.lastIDs) != 1 || cache.lastIDs[0] != projectID {
		t.Fatalf("expected.cacheInvalidation=[%s] actual=%v", projectID, cache.lastIDs)
	}
	if featureStore.refreshCalls != 1 {
		t.Fatalf("expected.featureRefreshCalls=1 actual=%d", featureStore.refreshCalls)
	}
	if featureStore.lastProjectID != projectID {
		t.Fatalf("expected.featureRefreshProjectID=%s actual=%s", projectID, featureStore.lastProjectID)
	}
}
