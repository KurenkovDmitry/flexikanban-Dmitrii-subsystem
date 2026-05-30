package app

import (
	"context"
	"errors"
	"testing"
	"time"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
)

type invitationProjectRepoMock struct {
	project       *domain.Project
	getByIDFn     func(context.Context, uuid.UUID, uuid.UUID) (*domain.Project, error)
	getByIDsFn    func(context.Context, []uuid.UUID, uuid.UUID) ([]*domain.Project, error)
	projectsByID  map[uuid.UUID]*domain.Project
	lastProjectID uuid.UUID
	lastUserID    uuid.UUID
}

func (m *invitationProjectRepoMock) Create(context.Context, *domain.Project) error {
	return nil
}

func (m *invitationProjectRepoMock) Update(context.Context, *domain.ProjectUpdate) error {
	return nil
}

func (m *invitationProjectRepoMock) Delete(context.Context, uuid.UUID, uuid.UUID) error {
	return nil
}

func (m *invitationProjectRepoMock) GetByID(ctx context.Context, id uuid.UUID, userID uuid.UUID) (*domain.Project, error) {
	m.lastProjectID = id
	m.lastUserID = userID
	if m.getByIDFn != nil {
		return m.getByIDFn(ctx, id, userID)
	}
	if m.project == nil {
		return nil, domain.ErrNotFound
	}
	return m.project, nil
}

func (m *invitationProjectRepoMock) GetByIDs(ctx context.Context, ids []uuid.UUID, userID uuid.UUID) ([]*domain.Project, error) {
	if m.getByIDsFn != nil {
		return m.getByIDsFn(ctx, ids, userID)
	}
	if len(m.projectsByID) == 0 {
		return nil, nil
	}
	projects := make([]*domain.Project, 0, len(ids))
	for _, id := range ids {
		project, ok := m.projectsByID[id]
		if !ok || project == nil {
			continue
		}
		projects = append(projects, project)
	}
	return projects, nil
}

func (m *invitationProjectRepoMock) ListByUser(context.Context, uuid.UUID) ([]*domain.Project, error) {
	return nil, nil
}

func (m *invitationProjectRepoMock) CountByUser(context.Context, uuid.UUID) (int, error) {
	return 0, nil
}

func (m *invitationProjectRepoMock) Reorder(context.Context, uuid.UUID, []uuid.UUID) error {
	return nil
}

func (m *invitationProjectRepoMock) CreateTemplate(context.Context, *domain.ProjectTemplate) error {
	return nil
}

func (m *invitationProjectRepoMock) GetTemplateByID(context.Context, uuid.UUID, uuid.UUID) (*domain.ProjectTemplate, error) {
	return nil, nil
}

func (m *invitationProjectRepoMock) ListTemplates(context.Context, uuid.UUID) ([]*domain.ProjectTemplate, error) {
	return nil, nil
}

func (m *invitationProjectRepoMock) DeleteTemplate(context.Context, uuid.UUID, uuid.UUID) error {
	return nil
}

func (m *invitationProjectRepoMock) AddFile(context.Context, *domain.ProjectFile, uuid.UUID) error {
	return nil
}

func (m *invitationProjectRepoMock) GetFileByID(context.Context, uuid.UUID, uuid.UUID) (*domain.ProjectFile, error) {
	return nil, nil
}

func (m *invitationProjectRepoMock) ListFiles(context.Context, uuid.UUID, uuid.UUID) ([]*domain.ProjectFile, error) {
	return nil, nil
}

func (m *invitationProjectRepoMock) CountFiles(context.Context, uuid.UUID, uuid.UUID) (int, error) {
	return 0, nil
}

func (m *invitationProjectRepoMock) DeleteFile(context.Context, uuid.UUID, uuid.UUID) error {
	return nil
}

func (m *invitationProjectRepoMock) UpdateAvatar(context.Context, uuid.UUID, uuid.UUID, string, string, *string, bool) error {
	return nil
}

func (m *invitationProjectRepoMock) ClearAvatar(context.Context, uuid.UUID, uuid.UUID) error {
	return nil
}

type invitationRepoMock struct {
	record         *domain.InvitationToken
	err            error
	lastToken      string
	lastInviteeID  uuid.UUID
	lastConfirmed  time.Time
	upserted       []uuid.UUID
	createdToken   *domain.InvitationToken
	deletedProject uuid.UUID
	upsertFn       func(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, map[string]interface{}) error
	createTokenFn  func(context.Context, *domain.InvitationToken) error
	deleteTokensFn func(context.Context, uuid.UUID, uuid.UUID, uuid.UUID) error
	confirmTokenFn func(context.Context, string, uuid.UUID, time.Time) (*domain.InvitationToken, error)
}

func (m *invitationRepoMock) UpsertInvitation(ctx context.Context, inviteeID uuid.UUID, inviterID uuid.UUID, projectID uuid.UUID, accessRights map[string]interface{}) error {
	m.upserted = append(m.upserted, projectID)
	if m.upsertFn != nil {
		return m.upsertFn(ctx, inviteeID, inviterID, projectID, accessRights)
	}
	return nil
}

func (m *invitationRepoMock) CreateToken(ctx context.Context, token *domain.InvitationToken) error {
	m.createdToken = token
	if m.createTokenFn != nil {
		return m.createTokenFn(ctx, token)
	}
	return nil
}

func (m *invitationRepoMock) DeleteTokens(ctx context.Context, inviteeID uuid.UUID, inviterID uuid.UUID, projectID uuid.UUID) error {
	m.deletedProject = projectID
	if m.deleteTokensFn != nil {
		return m.deleteTokensFn(ctx, inviteeID, inviterID, projectID)
	}
	return nil
}

func (m *invitationRepoMock) GetTokenByValue(context.Context, string) (*domain.InvitationToken, error) {
	return nil, nil
}

func (m *invitationRepoMock) ConfirmInvitation(ctx context.Context, token string, inviteeID uuid.UUID, confirmedAt time.Time) (*domain.InvitationToken, error) {
	m.lastToken = token
	m.lastInviteeID = inviteeID
	m.lastConfirmed = confirmedAt
	if m.confirmTokenFn != nil {
		return m.confirmTokenFn(ctx, token, inviteeID, confirmedAt)
	}
	if m.err != nil {
		return nil, m.err
	}
	return m.record, nil
}

type invitationUserRepoMock struct {
	userID uuid.UUID
	err    error
	email  string
}

func (m *invitationUserRepoMock) GetUserIDByEmail(_ context.Context, email string) (uuid.UUID, error) {
	m.email = email
	if m.err != nil {
		return uuid.Nil, m.err
	}
	return m.userID, nil
}

type invitationEmailSenderMock struct {
	to      string
	subject string
	body    string
	err     error
}

func (m *invitationEmailSenderMock) Send(_ context.Context, to, subject, body string) error {
	m.to = to
	m.subject = subject
	m.body = body
	return m.err
}

func (m *invitationEmailSenderMock) Close() {}

type invitationBoardRepoMock struct {
	getBoardByIDFn        func(context.Context, uuid.UUID, uuid.UUID, uuid.UUID) (*domain.Board, error)
	listBoardsByProjectFn func(context.Context, uuid.UUID, uuid.UUID) ([]*domain.Board, error)
}

func (m *invitationBoardRepoMock) CreateBoard(context.Context, *domain.Board) error { return nil }
func (m *invitationBoardRepoMock) UpdateBoard(context.Context, *domain.BoardUpdate) error {
	return nil
}
func (m *invitationBoardRepoMock) DeleteBoard(context.Context, uuid.UUID, uuid.UUID, uuid.UUID) error {
	return nil
}
func (m *invitationBoardRepoMock) GetBoardByID(ctx context.Context, id uuid.UUID, projectID uuid.UUID, userID uuid.UUID) (*domain.Board, error) {
	if m.getBoardByIDFn != nil {
		return m.getBoardByIDFn(ctx, id, projectID, userID)
	}
	return nil, nil
}
func (m *invitationBoardRepoMock) ListBoardsByProject(ctx context.Context, projectID uuid.UUID, userID uuid.UUID) ([]*domain.Board, error) {
	if m.listBoardsByProjectFn != nil {
		return m.listBoardsByProjectFn(ctx, projectID, userID)
	}
	return nil, nil
}
func (m *invitationBoardRepoMock) ReorderBoards(context.Context, uuid.UUID, uuid.UUID, []uuid.UUID) error {
	return nil
}
func (m *invitationBoardRepoMock) AddBoardFile(context.Context, *domain.BoardFile, uuid.UUID) error {
	return nil
}
func (m *invitationBoardRepoMock) GetBoardFileByID(context.Context, uuid.UUID, uuid.UUID) (*domain.BoardFile, error) {
	return nil, nil
}
func (m *invitationBoardRepoMock) ListBoardFiles(context.Context, uuid.UUID, uuid.UUID) ([]*domain.BoardFile, error) {
	return nil, nil
}
func (m *invitationBoardRepoMock) CountBoardFiles(context.Context, uuid.UUID, uuid.UUID) (int, error) {
	return 0, nil
}
func (m *invitationBoardRepoMock) DeleteBoardFile(context.Context, uuid.UUID, uuid.UUID) error {
	return nil
}
func (m *invitationBoardRepoMock) CreateTemplate(context.Context, *domain.BoardTemplate) error {
	return nil
}
func (m *invitationBoardRepoMock) GetTemplateByID(context.Context, uuid.UUID, uuid.UUID) (*domain.BoardTemplate, error) {
	return nil, nil
}
func (m *invitationBoardRepoMock) ListTemplates(context.Context, uuid.UUID) ([]*domain.BoardTemplate, error) {
	return nil, nil
}
func (m *invitationBoardRepoMock) DeleteTemplate(context.Context, uuid.UUID, uuid.UUID) error {
	return nil
}

type invitationTaskRepoMock struct {
	listTasksByBoardFn func(context.Context, uuid.UUID, uuid.UUID, uuid.UUID) ([]*domain.Task, error)
}

func (m *invitationTaskRepoMock) CreateTask(context.Context, *domain.Task, uuid.UUID, uuid.UUID, uuid.UUID) error {
	return nil
}
func (m *invitationTaskRepoMock) UpdateTask(context.Context, *domain.TaskUpdate) error { return nil }
func (m *invitationTaskRepoMock) DeleteTask(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID) error {
	return nil
}
func (m *invitationTaskRepoMock) GetTaskByID(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID) (*domain.Task, error) {
	return nil, nil
}
func (m *invitationTaskRepoMock) GetTasksByIDs(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, []uuid.UUID) ([]*domain.Task, error) {
	return nil, nil
}
func (m *invitationTaskRepoMock) ListTasksByBoard(ctx context.Context, boardID uuid.UUID, projectID uuid.UUID, userID uuid.UUID) ([]*domain.Task, error) {
	if m.listTasksByBoardFn != nil {
		return m.listTasksByBoardFn(ctx, boardID, projectID, userID)
	}
	return nil, nil
}
func (m *invitationTaskRepoMock) ListTasksBySubProjectID(context.Context, uuid.UUID, uuid.UUID) ([]*domain.Task, error) {
	return nil, nil
}
func (m *invitationTaskRepoMock) MoveTask(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID, []uuid.UUID, *int) error {
	return nil
}
func (m *invitationTaskRepoMock) AddTaskFile(context.Context, *domain.TaskFile, uuid.UUID, uuid.UUID) error {
	return nil
}
func (m *invitationTaskRepoMock) GetTaskFileByID(context.Context, uuid.UUID, uuid.UUID) (*domain.TaskFile, error) {
	return nil, nil
}
func (m *invitationTaskRepoMock) ListTaskFiles(context.Context, uuid.UUID, uuid.UUID) ([]*domain.TaskFile, error) {
	return nil, nil
}
func (m *invitationTaskRepoMock) CountTaskFiles(context.Context, uuid.UUID, uuid.UUID) (int, error) {
	return 0, nil
}
func (m *invitationTaskRepoMock) DeleteTaskFile(context.Context, uuid.UUID, uuid.UUID) error {
	return nil
}
func (m *invitationTaskRepoMock) UpsertTaskKanoAnalysis(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID, string, *int64, *string) error {
	return nil
}
func (m *invitationTaskRepoMock) UpsertTaskMoscowAnalysis(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID, string, *int64, *string) error {
	return nil
}
func (m *invitationTaskRepoMock) GetTaskKanoAnalysis(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID) (*domain.TaskAnalysisAspect, error) {
	return nil, nil
}
func (m *invitationTaskRepoMock) GetTaskMoscowAnalysis(context.Context, uuid.UUID, uuid.UUID, uuid.UUID, uuid.UUID) (*domain.TaskAnalysisAspect, error) {
	return nil, nil
}

func TestInvitationUseCaseConfirmInvitationReturnsProject(t *testing.T) {
	t.Parallel()

	userID := uuid.New()
	projectID := uuid.New()
	project := &domain.Project{ID: projectID, UserID: uuid.New(), Title: "Shared project"}

	projectRepo := &invitationProjectRepoMock{project: project}
	invitationRepo := &invitationRepoMock{
		record: &domain.InvitationToken{
			ID:        uuid.New(),
			InviteeID: userID,
			InviterID: uuid.New(),
			ProjectID: projectID,
			Token:     "token-value",
			CreatedAt: time.Now().UTC(),
			ExpiresAt: time.Now().UTC().Add(time.Hour),
		},
	}

	uc := NewInvitationUseCase(projectRepo, invitationRepo, nil, nil, "", time.Hour)
	confirmed, err := uc.ConfirmInvitation(context.Background(), "  token-value  ", userID)
	if err != nil {
		t.Fatalf("expected.error=nil actual.error=%v", err)
	}

	if confirmed == nil || confirmed.ID != projectID {
		t.Fatalf("expected.project.id=%s actual=%v", projectID, confirmed)
	}
	if invitationRepo.lastToken != "token-value" {
		t.Fatalf("expected.token=token-value actual=%s", invitationRepo.lastToken)
	}
	if invitationRepo.lastInviteeID != userID {
		t.Fatalf("expected.inviteeID=%s actual=%s", userID, invitationRepo.lastInviteeID)
	}
	if invitationRepo.lastConfirmed.IsZero() {
		t.Fatalf("expected confirmed_at to be set")
	}
	if projectRepo.lastProjectID != projectID {
		t.Fatalf("expected.projectLookupID=%s actual=%s", projectID, projectRepo.lastProjectID)
	}
	if projectRepo.lastUserID != userID {
		t.Fatalf("expected.projectLookupUser=%s actual=%s", userID, projectRepo.lastUserID)
	}
}

func TestInvitationUseCaseConfirmInvitationPropagatesProjectAccessError(t *testing.T) {
	t.Parallel()

	userID := uuid.New()
	projectID := uuid.New()
	projectRepo := &invitationProjectRepoMock{
		getByIDFn: func(context.Context, uuid.UUID, uuid.UUID) (*domain.Project, error) {
			return nil, domain.ErrNotFound
		},
	}
	invitationRepo := &invitationRepoMock{
		record: &domain.InvitationToken{
			ID:        uuid.New(),
			InviteeID: userID,
			InviterID: uuid.New(),
			ProjectID: projectID,
			Token:     "token-value",
			CreatedAt: time.Now().UTC(),
			ExpiresAt: time.Now().UTC().Add(time.Hour),
		},
	}

	uc := NewInvitationUseCase(projectRepo, invitationRepo, nil, nil, "", time.Hour)
	_, err := uc.ConfirmInvitation(context.Background(), "token-value", userID)
	if !errors.Is(err, domain.ErrNotFound) {
		t.Fatalf("expected=ErrNotFound actual.error=%v", err)
	}
}

func TestInvitationUseCaseInviteUserCreatesScopedTokenForSelectedNestedProjects(t *testing.T) {
	t.Parallel()

	inviterID := uuid.New()
	inviteeID := uuid.New()
	rootProjectID := uuid.New()
	childAID := uuid.New()
	childBID := uuid.New()
	rootBoardID := uuid.New()

	projectRepo := &invitationProjectRepoMock{
		project: &domain.Project{ID: rootProjectID, UserID: inviterID, Title: "Root"},
		projectsByID: map[uuid.UUID]*domain.Project{
			childAID: &domain.Project{ID: childAID, UserID: inviterID, Title: "Child A"},
			childBID: &domain.Project{ID: childBID, UserID: inviterID, Title: "Child B"},
		},
	}
	boardRepo := &invitationBoardRepoMock{
		listBoardsByProjectFn: func(_ context.Context, projectID uuid.UUID, userID uuid.UUID) ([]*domain.Board, error) {
			if userID != inviterID {
				t.Fatalf("expected.userID=%s actual=%s", inviterID, userID)
			}
			switch projectID {
			case rootProjectID:
				return []*domain.Board{{ID: rootBoardID, ProjectID: rootProjectID, Title: "Root Board"}}, nil
			case childAID, childBID:
				return []*domain.Board{}, nil
			default:
				return nil, domain.ErrNotFound
			}
		},
	}
	taskRepo := &invitationTaskRepoMock{
		listTasksByBoardFn: func(_ context.Context, boardID uuid.UUID, projectID uuid.UUID, userID uuid.UUID) ([]*domain.Task, error) {
			if userID != inviterID {
				t.Fatalf("expected.userID=%s actual=%s", inviterID, userID)
			}
			if boardID != rootBoardID || projectID != rootProjectID {
				return []*domain.Task{}, nil
			}
			return []*domain.Task{
				{ID: uuid.New(), BoardID: rootBoardID, Title: "Parent A", SubProjectID: &childAID},
				{ID: uuid.New(), BoardID: rootBoardID, Title: "Parent B", SubProjectID: &childBID},
			}, nil
		},
	}
	userRepo := &invitationUserRepoMock{userID: inviteeID}
	emailSender := &invitationEmailSenderMock{}
	invitationRepo := &invitationRepoMock{}

	uc := NewInvitationUseCase(projectRepo, invitationRepo, userRepo, emailSender, "https://app.local/invite", time.Hour)
	uc.SetHierarchyRepositories(boardRepo, taskRepo)

	if err := uc.InviteUser(
		context.Background(),
		rootProjectID,
		inviterID,
		"invitee@example.com",
		map[string]interface{}{"role": "viewer"},
		[]uuid.UUID{childAID},
		false,
	); err != nil {
		t.Fatalf("expected.error=nil actual.error=%v", err)
	}

	if len(invitationRepo.upserted) != 2 {
		t.Fatalf("expected.upsert-count=2 actual=%d", len(invitationRepo.upserted))
	}
	if invitationRepo.upserted[0] != rootProjectID {
		t.Fatalf("expected.first-upsert=root actual=%s", invitationRepo.upserted[0])
	}
	if invitationRepo.upserted[1] != childAID {
		t.Fatalf("expected.second-upsert=childA actual=%s", invitationRepo.upserted[1])
	}
	if invitationRepo.deletedProject != rootProjectID {
		t.Fatalf("expected.deleted-token-project=%s actual=%s", rootProjectID, invitationRepo.deletedProject)
	}
	if invitationRepo.createdToken == nil {
		t.Fatal("expected token to be created")
	}
	if invitationRepo.createdToken.ProjectID != rootProjectID {
		t.Fatalf("expected.token.projectID=%s actual=%s", rootProjectID, invitationRepo.createdToken.ProjectID)
	}
	scope := invitationRepo.createdToken.ScopeProjectIDs()
	if len(scope) != 2 {
		t.Fatalf("expected.scope-size=2 actual=%d", len(scope))
	}
	if scope[0] != rootProjectID || scope[1] != childAID {
		t.Fatalf("expected.scope=[%s %s] actual=%v", rootProjectID, childAID, scope)
	}
	if emailSender.to != "invitee@example.com" {
		t.Fatalf("expected.email.to=invitee@example.com actual=%s", emailSender.to)
	}
}

func TestInvitationUseCaseInviteUserRejectsProjectOutsideNestedScope(t *testing.T) {
	t.Parallel()

	inviterID := uuid.New()
	inviteeID := uuid.New()
	rootProjectID := uuid.New()
	childID := uuid.New()
	outsideProjectID := uuid.New()
	rootBoardID := uuid.New()

	projectRepo := &invitationProjectRepoMock{
		project: &domain.Project{ID: rootProjectID, UserID: inviterID, Title: "Root"},
		projectsByID: map[uuid.UUID]*domain.Project{
			childID: &domain.Project{ID: childID, UserID: inviterID, Title: "Child"},
		},
	}
	boardRepo := &invitationBoardRepoMock{
		listBoardsByProjectFn: func(_ context.Context, projectID uuid.UUID, _ uuid.UUID) ([]*domain.Board, error) {
			if projectID == rootProjectID {
				return []*domain.Board{{ID: rootBoardID, ProjectID: rootProjectID, Title: "Root Board"}}, nil
			}
			return []*domain.Board{}, nil
		},
	}
	taskRepo := &invitationTaskRepoMock{
		listTasksByBoardFn: func(_ context.Context, boardID uuid.UUID, projectID uuid.UUID, _ uuid.UUID) ([]*domain.Task, error) {
			if boardID == rootBoardID && projectID == rootProjectID {
				return []*domain.Task{{ID: uuid.New(), BoardID: rootBoardID, Title: "Parent", SubProjectID: &childID}}, nil
			}
			return []*domain.Task{}, nil
		},
	}
	userRepo := &invitationUserRepoMock{userID: inviteeID}
	emailSender := &invitationEmailSenderMock{}
	invitationRepo := &invitationRepoMock{}

	uc := NewInvitationUseCase(projectRepo, invitationRepo, userRepo, emailSender, "", time.Hour)
	uc.SetHierarchyRepositories(boardRepo, taskRepo)

	err := uc.InviteUser(
		context.Background(),
		rootProjectID,
		inviterID,
		"invitee@example.com",
		nil,
		[]uuid.UUID{outsideProjectID},
		false,
	)
	if !errors.Is(err, domain.ErrInvalidInput) {
		t.Fatalf("expected=ErrInvalidInput actual.error=%v", err)
	}
	if invitationRepo.createdToken != nil {
		t.Fatal("expected no token on invalid nested scope")
	}
}
