package http

import (
	"context"
	"testing"
	"time"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
	"project-service-main/internal/moderation"
)

func TestShouldIgnoreSafeModeTitleUpdate(t *testing.T) {
	t.Parallel()

	incoming := "s***"
	rawTitle := "shit"
	moderated := "s***"
	project := &domain.Project{
		Title:          rawTitle,
		TitleModerated: &moderated,
	}

	if !shouldIgnoreSafeModeTitleUpdate(project, &incoming) {
		t.Fatalf("expected safe mode title echo to be ignored")
	}
}

func TestShouldNotIgnoreSafeModeTitleUpdateWhenRawAlreadyEqualsModerated(t *testing.T) {
	t.Parallel()

	incoming := "s***"
	rawTitle := "s***"
	moderated := "s***"
	project := &domain.Project{
		Title:          rawTitle,
		TitleModerated: &moderated,
	}

	if shouldIgnoreSafeModeTitleUpdate(project, &incoming) {
		t.Fatalf("did not expect title update to be ignored when raw already equals moderated")
	}
}

func TestShouldIgnoreSafeModeCommentUpdate(t *testing.T) {
	t.Parallel()

	incoming := "###"
	rawComment := "badword"
	moderated := "###"
	project := &domain.Project{
		Comment:          &rawComment,
		CommentModerated: &moderated,
	}

	if !shouldIgnoreSafeModeCommentUpdate(project, &incoming) {
		t.Fatalf("expected safe mode comment echo to be ignored")
	}
}

func TestShouldIgnoreSafeModeTaskTitleUpdate(t *testing.T) {
	t.Parallel()

	incoming := "s***"
	moderated := "s***"
	task := &domain.Task{
		Title:          "shit",
		TitleModerated: &moderated,
	}

	if !shouldIgnoreSafeModeTaskTitleUpdate(task, &incoming) {
		t.Fatalf("expected safe mode task title echo to be ignored")
	}
}

func TestShouldIgnoreSafeModeTaskDescriptionUpdate(t *testing.T) {
	t.Parallel()

	incoming := "b***"
	raw := "badword"
	moderated := "b***"
	task := &domain.Task{
		Description:          &raw,
		DescriptionModerated: &moderated,
	}

	if !shouldIgnoreSafeModeTaskDescriptionUpdate(task, &incoming) {
		t.Fatalf("expected safe mode task description echo to be ignored")
	}
}

func TestShouldIgnoreSafeModeTaskCommentUpdate(t *testing.T) {
	t.Parallel()

	incoming := "###"
	raw := "badword"
	moderated := "###"
	task := &domain.Task{
		Comment:          &raw,
		CommentModerated: &moderated,
	}

	if !shouldIgnoreSafeModeTaskCommentUpdate(task, &incoming) {
		t.Fatalf("expected safe mode task comment echo to be ignored")
	}
}

func TestApplySafeModeTaskUsesModeratedTitleEvenWhenEmpty(t *testing.T) {
	t.Parallel()

	empty := ""
	task := &domain.Task{
		Title:          "raw",
		TitleModerated: &empty,
	}

	applySafeModeTask(task, true)

	if task.Title != "" {
		t.Fatalf("expected empty moderated title to replace raw content")
	}
}

func TestNewEditableProjectResponseKeepsRawAndSafeModeVariants(t *testing.T) {
	t.Parallel()

	rawComment := "badword"
	moderatedTitle := "p***"
	moderatedComment := "b***"
	project := &domain.Project{
		Title:            "project",
		TitleModerated:   &moderatedTitle,
		Comment:          &rawComment,
		CommentModerated: &moderatedComment,
	}

	response := newEditableProjectResponse(project)

	if response.Raw == nil || response.Raw.Title != "project" {
		t.Fatalf("expected raw project title to remain unchanged")
	}
	if response.SafeMode == nil || response.SafeMode.Title != "p***" {
		t.Fatalf("expected safe-mode project title actual=%v", response.SafeMode)
	}
	if response.Raw.Comment == nil || *response.Raw.Comment != "badword" {
		t.Fatalf("expected raw project comment actual=%v", response.Raw.Comment)
	}
	if response.SafeMode.Comment == nil || *response.SafeMode.Comment != "b***" {
		t.Fatalf("expected safe-mode project comment actual=%v", response.SafeMode.Comment)
	}
}

func TestNewEditableBoardResponseKeepsRawAndSafeModeVariants(t *testing.T) {
	t.Parallel()

	rawComment := "board raw"
	moderatedTitle := "b***"
	moderatedComment := "c***"
	board := &domain.Board{
		Title:            "board",
		TitleModerated:   &moderatedTitle,
		Comment:          &rawComment,
		CommentModerated: &moderatedComment,
	}

	response := newEditableBoardResponse(board)

	if response.Raw == nil || response.Raw.Title != "board" {
		t.Fatalf("expected raw board title to remain unchanged")
	}
	if response.SafeMode == nil || response.SafeMode.Title != "b***" {
		t.Fatalf("expected safe-mode board title actual=%v", response.SafeMode)
	}
	if response.Raw.Comment == nil || *response.Raw.Comment != "board raw" {
		t.Fatalf("expected raw board comment actual=%v", response.Raw.Comment)
	}
	if response.SafeMode.Comment == nil || *response.SafeMode.Comment != "c***" {
		t.Fatalf("expected safe-mode board comment actual=%v", response.SafeMode.Comment)
	}
}

func TestNewEditableColumnResponseKeepsRawAndSafeModeVariants(t *testing.T) {
	t.Parallel()

	rawComment := "column raw"
	moderatedTitle := "c***"
	moderatedComment := "x***"
	column := &domain.Column{
		Title:            "column",
		TitleModerated:   &moderatedTitle,
		Comment:          &rawComment,
		CommentModerated: &moderatedComment,
	}

	response := newEditableColumnResponse(column)

	if response.Raw == nil || response.Raw.Title != "column" {
		t.Fatalf("expected raw column title to remain unchanged")
	}
	if response.SafeMode == nil || response.SafeMode.Title != "c***" {
		t.Fatalf("expected safe-mode column title actual=%v", response.SafeMode)
	}
	if response.Raw.Comment == nil || *response.Raw.Comment != "column raw" {
		t.Fatalf("expected raw column comment actual=%v", response.Raw.Comment)
	}
	if response.SafeMode.Comment == nil || *response.SafeMode.Comment != "x***" {
		t.Fatalf("expected safe-mode column comment actual=%v", response.SafeMode.Comment)
	}
}

func TestNewEditableTaskResponseKeepsRawAndSafeModeVariants(t *testing.T) {
	t.Parallel()

	rawDescription := "task raw"
	rawComment := "comment raw"
	moderatedTitle := "t***"
	moderatedDescription := "d***"
	moderatedComment := "c***"
	task := &domain.Task{
		Title:                "task",
		TitleModerated:       &moderatedTitle,
		Description:          &rawDescription,
		DescriptionModerated: &moderatedDescription,
		Comment:              &rawComment,
		CommentModerated:     &moderatedComment,
	}

	response := newEditableTaskResponse(task)

	if response.Raw == nil || response.Raw.Title != "task" {
		t.Fatalf("expected raw task title to remain unchanged")
	}
	if response.SafeMode == nil || response.SafeMode.Title != "t***" {
		t.Fatalf("expected safe-mode task title actual=%v", response.SafeMode)
	}
	if response.Raw.Description == nil || *response.Raw.Description != "task raw" {
		t.Fatalf("expected raw task description actual=%v", response.Raw.Description)
	}
	if response.SafeMode.Description == nil || *response.SafeMode.Description != "d***" {
		t.Fatalf("expected safe-mode task description actual=%v", response.SafeMode.Description)
	}
	if response.Raw.Comment == nil || *response.Raw.Comment != "comment raw" {
		t.Fatalf("expected raw task comment actual=%v", response.Raw.Comment)
	}
	if response.SafeMode.Comment == nil || *response.SafeMode.Comment != "c***" {
		t.Fatalf("expected safe-mode task comment actual=%v", response.SafeMode.Comment)
	}
}

func TestApplySafeModeTaskForViewerSkipsMaskingForRecentEditor(t *testing.T) {
	t.Parallel()

	userID := uuid.New()
	taskID := uuid.New()
	moderated := "s***"
	task := &domain.Task{
		ID:             taskID,
		Title:          "shit",
		TitleModerated: &moderated,
	}
	handler := &ProjectHandler{}

	handler.allowRawTaskForViewer(userID, taskID)
	handler.applySafeModeTaskForViewer(task, true, userID)

	if task.Title != "shit" {
		t.Fatalf("expected raw title to remain visible for recent editor actual=%s", task.Title)
	}
}

func TestViewerCanSeeRawTaskExpires(t *testing.T) {
	t.Parallel()

	userID := uuid.New()
	taskID := uuid.New()
	handler := &ProjectHandler{
		taskRawVisibility: map[uuid.UUID]map[uuid.UUID]time.Time{
			userID: {
				taskID: time.Now().Add(-time.Second),
			},
		},
	}

	if handler.viewerCanSeeRawTask(userID, taskID) {
		t.Fatalf("expected expired raw visibility to be rejected")
	}
	if _, ok := handler.taskRawVisibility[userID][taskID]; ok {
		t.Fatalf("expected expired raw visibility entry to be cleaned up")
	}
}

func TestTaskMovedEventDataIncludesColumnIDAlias(t *testing.T) {
	t.Parallel()

	position := 2
	data := taskMovedEventData(MoveTaskRequest{
		ToColumnID: "column-2",
		OrderedIDs: []string{"task-1", "task-2"},
		Position:   &position,
	})

	if data["to_column_id"] != "column-2" {
		t.Fatalf("expected to_column_id alias")
	}
	if data["column_id"] != "column-2" {
		t.Fatalf("expected column_id alias")
	}
}

func TestModerationJobMetadataIncludesRequestUserID(t *testing.T) {
	t.Parallel()

	userID := uuid.New()
	source := map[string]string{"scope": "task"}

	metadata := moderationJobMetadata(withRequestUserID(context.Background(), userID), source)

	if metadata["scope"] != "task" {
		t.Fatalf("expected metadata to preserve existing values")
	}
	if metadata[moderation.MetadataUserID] != userID.String() {
		t.Fatalf("expected user_id metadata=%s actual=%s", userID, metadata[moderation.MetadataUserID])
	}
	if _, exists := source[moderation.MetadataUserID]; exists {
		t.Fatalf("expected source metadata map to stay untouched")
	}
}

func TestModerationEventActorIDUsesPendingWait(t *testing.T) {
	t.Parallel()

	handler := &ProjectHandler{}
	entityID := uuid.New()
	actorID := uuid.New()

	release := handler.beginPendingModeration(entityID, actorID)
	if got := handler.moderationEventActorID(moderation.AppliedEvent{
		EntityID: entityID,
		ActorID:  actorID,
	}); got != actorID {
		t.Fatalf("expected pending actor_id=%s actual=%s", actorID, got)
	}

	release()

	if got := handler.moderationEventActorID(moderation.AppliedEvent{
		EntityID: entityID,
		ActorID:  actorID,
	}); got != uuid.Nil {
		t.Fatalf("expected actor_id to be cleared after wait, actual=%s", got)
	}
}
