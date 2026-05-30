package app

import (
	"context"
	"errors"
	"github.com/google/uuid"
	"project-service-main/internal/domain"
	"testing"
)

func TestExternalProjectUseCaseGuardrails(t *testing.T) {
	t.Parallel()

	uc := NewProjectUseCase(nil, nil, nil, nil, nil, nil, nil)

	createInput := CreateProjectInput{}
	if _, err := uc.CreateProject(context.Background(), createInput); !errors.Is(err, domain.ErrInvalidInput) {
		t.Fatalf("create-project without user expected=ErrInvalidInput actual.error=%v", err)
	}

	updateInput := UpdateProjectInput{}
	updateInput.ID = uuid.New()
	updateInput.UserID = uuid.New()
	if _, err := uc.UpdateProject(context.Background(), updateInput); !errors.Is(err, domain.ErrInvalidInput) {
		t.Fatalf("update-project without fields expected=ErrInvalidInput actual.error=%v", err)
	}

	userID := uuid.New()
	ordered := []uuid.UUID{uuid.New(), uuid.New(), uuid.Nil}
	if err := uc.ReorderProjects(context.Background(), userID, ordered); !errors.Is(err, domain.ErrInvalidInput) {
		t.Fatalf("reorder-projects with nil id expected=ErrInvalidInput actual.error=%v", err)
	}
}

func TestExternalBoardUseCaseGuardrails(t *testing.T) {
	t.Parallel()

	uc := NewBoardUseCase(nil, nil)
	createInput := CreateBoardInput{}
	if _, err := uc.CreateBoard(context.Background(), createInput); !errors.Is(err, domain.ErrInvalidInput) {
		t.Fatalf("create-board invalid input expected=ErrInvalidInput actual.error=%v", err)
	}

	updateInput := UpdateBoardInput{}
	updateInput.ID = uuid.New()
	updateInput.ProjectID = uuid.New()
	updateInput.UserID = uuid.New()
	if _, err := uc.UpdateBoard(context.Background(), updateInput); !errors.Is(err, domain.ErrInvalidInput) {
		t.Fatalf("update-board without fields expected=ErrInvalidInput actual.error=%v", err)
	}

	reorder := ReorderBoardsInput{}
	reorder.ProjectID = uuid.New()
	reorder.UserID = uuid.New()
	reorder.BoardIDs = []uuid.UUID{}
	if err := uc.ReorderBoards(context.Background(), reorder); !errors.Is(err, domain.ErrInvalidInput) {
		t.Fatalf("reorder-boards empty expected=ErrInvalidInput actual.error=%v", err)
	}
}

func TestBoardInternalColumnUseCaseGuardrails(t *testing.T) {
	t.Parallel()

	uc := NewColumnUseCase(nil)
	if _, err := uc.CreateColumn(context.Background(), CreateColumnInput{}); !errors.Is(err, domain.ErrInvalidInput) {
		t.Fatalf("create-column invalid input expected=ErrInvalidInput actual.error=%v", err)
	}

	update := UpdateColumnInput{}
	update.ID = uuid.New()
	update.BoardID = uuid.New()
	update.ProjectID = uuid.New()
	update.UserID = uuid.New()
	if _, err := uc.UpdateColumn(context.Background(), update); !errors.Is(err, domain.ErrInvalidInput) {
		t.Fatalf("update-column without fields expected=ErrInvalidInput actual.error=%v", err)
	}

	reorder := ReorderColumnsInput{}
	reorder.ProjectID = uuid.New()
	reorder.BoardID = uuid.New()
	reorder.UserID = uuid.New()
	reorder.ColumnIDs = []uuid.UUID{}
	if err := uc.ReorderColumns(context.Background(), reorder); !errors.Is(err, domain.ErrInvalidInput) {
		t.Fatalf("reorder-columns empty expected=ErrInvalidInput actual.error=%v", err)
	}
}

func TestBoardInternalTaskUseCaseGuardrails(t *testing.T) {
	t.Parallel()

	uc := NewTaskUseCase(nil, nil, nil, nil, nil)
	if _, err := uc.CreateTask(context.Background(), CreateTaskInput{}); !errors.Is(err, domain.ErrInvalidInput) {
		t.Fatalf("create-task invalid input expected=ErrInvalidInput actual.error=%v", err)
	}

	update := UpdateTaskInput{}
	update.ID = uuid.New()
	update.ProjectID = uuid.New()
	update.BoardID = uuid.New()
	update.UserID = uuid.New()
	if _, err := uc.UpdateTask(context.Background(), update); !errors.Is(err, domain.ErrInvalidInput) {
		t.Fatalf("update-task without fields expected=ErrInvalidInput actual.error=%v", err)
	}

	move := MoveTaskInput{}
	move.ProjectID = uuid.New()
	move.BoardID = uuid.New()
	move.TaskID = uuid.New()
	move.UserID = uuid.New()
	if err := uc.MoveTask(context.Background(), move); !errors.Is(err, domain.ErrInvalidInput) {
		t.Fatalf("move-task without to-column expected=ErrInvalidInput actual.error=%v", err)
	}

	search := SearchTasksInput{}
	search.ProjectID = uuid.New()
	search.BoardID = uuid.New()
	search.UserID = uuid.New()
	limit := new(int)
	*limit = -1
	search.Limit = limit
	if _, _, err := uc.SearchTasks(context.Background(), search); !errors.Is(err, domain.ErrInvalidInput) {
		t.Fatalf("search-task negative-limit expected=ErrInvalidInput actual.error=%v", err)
	}
}
