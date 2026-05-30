package app

import (
	"context"
	"errors"
	"github.com/google/uuid"
	"project-service-main/internal/domain"
	"testing"
)

type mockAccessRepository struct {
	projectAllowed bool
	boardAllowed   bool
	taskAllowed    bool
	err            error
}

func (m *mockAccessRepository) HasProjectAccess(ctx context.Context, projectID, userID uuid.UUID) (bool, error) {
	if m.err != nil {
		return false, m.err
	}
	return m.projectAllowed, nil
}

func (m *mockAccessRepository) HasBoardAccess(ctx context.Context, projectID, boardID, userID uuid.UUID) (bool, error) {
	if m.err != nil {
		return false, m.err
	}
	return m.boardAllowed, nil
}

func (m *mockAccessRepository) HasTaskAccess(ctx context.Context, projectID, boardID, taskID, userID uuid.UUID) (bool, error) {
	if m.err != nil {
		return false, m.err
	}
	return m.taskAllowed, nil
}

type mockChatLinkRepository struct {
	created        *domain.ChatLink
	listProjectHit int
	listBoardHit   int
	listTaskHit    int
	projectLinks   []*domain.ChatLink
	boardLinks     []*domain.ChatLink
	taskLinks      []*domain.ChatLink
	getByChatID    map[string]*domain.ChatLink
	getByScope     func(chatType domain.ChatType, projectID uuid.UUID, boardID, taskID *uuid.UUID, userID uuid.UUID) (*domain.ChatLink, error)
	withScopeLock  func(ctx context.Context, scopeKey string, fn func(context.Context) error) error
}

func (m *mockChatLinkRepository) Create(ctx context.Context, link *domain.ChatLink) error {
	m.created = link
	return nil
}

func (m *mockChatLinkRepository) ListByProject(ctx context.Context, projectID, userID uuid.UUID) ([]*domain.ChatLink, error) {
	m.listProjectHit++
	if m.projectLinks != nil {
		out := make([]*domain.ChatLink, len(m.projectLinks))
		copy(out, m.projectLinks)
		return out, nil
	}
	out := make([]*domain.ChatLink, 1)
	item := new(domain.ChatLink)
	item.ChatID = "p"
	out[0] = item
	return out, nil
}

func (m *mockChatLinkRepository) ListByBoard(ctx context.Context, projectID, boardID, userID uuid.UUID) ([]*domain.ChatLink, error) {
	m.listBoardHit++
	if m.boardLinks != nil {
		out := make([]*domain.ChatLink, len(m.boardLinks))
		copy(out, m.boardLinks)
		return out, nil
	}
	out := make([]*domain.ChatLink, 1)
	item := new(domain.ChatLink)
	item.ChatID = "b"
	out[0] = item
	return out, nil
}

func (m *mockChatLinkRepository) ListByTask(ctx context.Context, projectID, boardID, taskID, userID uuid.UUID) ([]*domain.ChatLink, error) {
	m.listTaskHit++
	if m.taskLinks != nil {
		out := make([]*domain.ChatLink, len(m.taskLinks))
		copy(out, m.taskLinks)
		return out, nil
	}
	out := make([]*domain.ChatLink, 1)
	item := new(domain.ChatLink)
	item.ChatID = "t"
	out[0] = item
	return out, nil
}

func (m *mockChatLinkRepository) GetByChatIDForUser(ctx context.Context, chatID string, userID uuid.UUID) (*domain.ChatLink, error) {
	if m.getByChatID != nil {
		if item, ok := m.getByChatID[chatID]; ok {
			return item, nil
		}
	}
	item := new(domain.ChatLink)
	item.ChatID = chatID
	return item, nil
}

func (m *mockChatLinkRepository) GetByScopeForUser(ctx context.Context, chatType domain.ChatType, projectID uuid.UUID, boardID, taskID *uuid.UUID, userID uuid.UUID) (*domain.ChatLink, error) {
	if m.getByScope != nil {
		return m.getByScope(chatType, projectID, boardID, taskID, userID)
	}

	var items []*domain.ChatLink
	switch chatType {
	case domain.ChatTypeProject:
		items = m.projectLinks
	case domain.ChatTypeKanban:
		items = m.boardLinks
	case domain.ChatTypeTask:
		items = m.taskLinks
	default:
		return nil, domain.ErrInvalidChatType
	}

	for _, item := range items {
		if item == nil || item.ChatType != chatType || item.ProjectID != projectID {
			continue
		}
		switch chatType {
		case domain.ChatTypeProject:
			if item.BoardID == nil && item.TaskID == nil {
				return item, nil
			}
		case domain.ChatTypeKanban:
			if boardID != nil && item.BoardID != nil && *item.BoardID == *boardID && item.TaskID == nil {
				return item, nil
			}
		case domain.ChatTypeTask:
			if boardID != nil && taskID != nil && item.BoardID != nil && item.TaskID != nil && *item.BoardID == *boardID && *item.TaskID == *taskID {
				return item, nil
			}
		}
	}

	return nil, domain.ErrNotFound
}

func (m *mockChatLinkRepository) WithScopeLock(ctx context.Context, scopeKey string, fn func(context.Context) error) error {
	if m.withScopeLock != nil {
		return m.withScopeLock(ctx, scopeKey, fn)
	}
	return fn(ctx)
}

type mockNotificationRepository struct {
	gotWindow int
	gotPast   int
}

func (m *mockNotificationRepository) ListCandidates(ctx context.Context, windowHours int, pastHours int) ([]*domain.NotificationCandidate, error) {
	m.gotWindow = windowHours
	m.gotPast = pastHours
	return []*domain.NotificationCandidate{}, nil
}

func (m *mockNotificationRepository) StreamCandidates(
	ctx context.Context,
	windowHours int,
	pastHours int,
	batchSize int,
	yield func([]*domain.NotificationCandidate) error,
) error {
	m.gotWindow = windowHours
	m.gotPast = pastHours
	return yield([]*domain.NotificationCandidate{})
}

func TestExternalAccessUseCase(t *testing.T) {
	t.Parallel()

	repo := new(mockAccessRepository)
	repo.projectAllowed = true
	repo.boardAllowed = true
	repo.taskAllowed = true
	uc := NewAccessUseCase(repo)
	userID := uuid.New()
	projectID := uuid.New()
	boardID := uuid.New()
	taskID := uuid.New()

	if err := uc.EnsureProjectAccess(context.Background(), projectID, userID); err != nil {
		t.Fatalf("expected.project-access=nil actual.error=%v", err)
	}

	repo.projectAllowed = false
	if err := uc.EnsureProjectAccess(context.Background(), projectID, userID); !errors.Is(err, domain.ErrNotFound) {
		t.Fatalf("expected.project-access=ErrNotFound actual.error=%v", err)
	}

	repo.projectAllowed = true
	repo.err = errors.New("db")
	if err := uc.EnsureBoardAccess(context.Background(), projectID, boardID, userID); err == nil {
		t.Fatalf("expected.board-access repo error")
	}

	repo.err = nil
	repo.taskAllowed = false
	if err := uc.EnsureTaskAccess(context.Background(), projectID, boardID, taskID, userID); !errors.Is(err, domain.ErrNotFound) {
		t.Fatalf("expected.task-access=ErrNotFound actual.error=%v", err)
	}

	if err := uc.EnsureProjectAccess(context.Background(), uuid.Nil, userID); !errors.Is(err, domain.ErrInvalidInput) {
		t.Fatalf("input.nil-project expected=ErrInvalidInput actual.error=%v", err)
	}
}

func TestExternalValidateChatScope(t *testing.T) {
	t.Parallel()

	boardID := uuid.New()
	taskID := uuid.New()
	boardPtr := new(uuid.UUID)
	*boardPtr = boardID
	taskPtr := new(uuid.UUID)
	*taskPtr = taskID

	if err := validateChatScope(domain.ChatTypeProject, nil, nil); err != nil {
		t.Fatalf("project-scope expected.error=nil actual.error=%v", err)
	}
	if err := validateChatScope(domain.ChatTypeKanban, boardPtr, nil); err != nil {
		t.Fatalf("kanban-scope expected.error=nil actual.error=%v", err)
	}
	if err := validateChatScope(domain.ChatTypeTask, boardPtr, taskPtr); err != nil {
		t.Fatalf("task-scope expected.error=nil actual.error=%v", err)
	}
	if err := validateChatScope(domain.ChatTypeTask, nil, taskPtr); !errors.Is(err, domain.ErrInvalidInput) {
		t.Fatalf("task-without-board expected=ErrInvalidInput actual.error=%v", err)
	}
}

func TestExternalChatLinkUseCase(t *testing.T) {
	t.Parallel()

	accessRepo := new(mockAccessRepository)
	accessRepo.projectAllowed = true
	accessRepo.boardAllowed = true
	accessRepo.taskAllowed = true
	accessUC := NewAccessUseCase(accessRepo)
	chatRepo := new(mockChatLinkRepository)
	uc := NewChatLinkUseCase(accessUC, chatRepo)

	userID := uuid.New()
	projectID := uuid.New()
	boardID := uuid.New()
	taskID := uuid.New()
	boardPtr := new(uuid.UUID)
	*boardPtr = boardID
	taskPtr := new(uuid.UUID)
	*taskPtr = taskID

	createInput := CreateChatLinkInput{}
	createInput.UserID = userID
	createInput.ProjectID = projectID
	createInput.BoardID = boardPtr
	createInput.TaskID = taskPtr
	createInput.ChatID = "chat-1"
	createInput.ChatType = "task"
	link, err := uc.CreateLink(context.Background(), createInput)
	if err != nil {
		t.Fatalf("create-link expected.error=nil actual.error=%v", err)
	}
	if link == nil {
		t.Fatalf("expected.link non-nil")
	}
	if chatRepo.created == nil {
		t.Fatalf("expected.repo-create called")
	}

	listInput := ListChatLinksInput{}
	listInput.UserID = userID
	listInput.ProjectID = projectID

	links, err := uc.ListLinks(context.Background(), listInput)
	if err != nil {
		t.Fatalf("list-project expected.error=nil actual.error=%v", err)
	}
	if len(links) != 1 {
		t.Fatalf("expected.project-links=1 actual=%d", len(links))
	}

	listInput.BoardID = boardPtr
	links, err = uc.ListLinks(context.Background(), listInput)
	if err != nil {
		t.Fatalf("list-board expected.error=nil actual.error=%v", err)
	}
	if len(links) != 1 {
		t.Fatalf("expected.board-links=1 actual=%d", len(links))
	}

	listInput.TaskID = taskPtr
	links, err = uc.ListLinks(context.Background(), listInput)
	if err != nil {
		t.Fatalf("list-task expected.error=nil actual.error=%v", err)
	}
	if len(links) != 1 {
		t.Fatalf("expected.task-links=1 actual=%d", len(links))
	}

	if _, err := uc.GetByChatIDForUser(context.Background(), " ", userID); !errors.Is(err, domain.ErrInvalidChatID) {
		t.Fatalf("input.empty-chat-id expected=ErrInvalidChatID actual.error=%v", err)
	}
}

func TestExternalNotificationUseCase(t *testing.T) {
	t.Parallel()

	var nilUC *NotificationUseCase
	if _, err := nilUC.ListCandidates(context.Background(), 1, 0); !errors.Is(err, domain.ErrInternal) {
		t.Fatalf("nil-usecase expected=ErrInternal actual.error=%v", err)
	}

	repo := new(mockNotificationRepository)
	uc := NewNotificationUseCase(repo)
	_, err := uc.ListCandidates(context.Background(), 0, -7)
	if err != nil {
		t.Fatalf("list-candidates expected.error=nil actual.error=%v", err)
	}
	if repo.gotWindow != 24 {
		t.Fatalf("input.window=0 expected.window=24 actual.window=%d", repo.gotWindow)
	}
	if repo.gotPast != 0 {
		t.Fatalf("input.past=-7 expected.past=0 actual.past=%d", repo.gotPast)
	}
}
