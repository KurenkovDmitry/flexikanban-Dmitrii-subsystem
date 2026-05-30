package app

import (
	"context"
	"crypto/rand"
	"encoding/base64"
	"errors"
	"fmt"
	"html"
	"net/mail"
	"strings"
	"time"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
	"project-service-main/internal/ports"
)

type InvitationUseCase struct {
	projectRepo    ports.ProjectRepository
	invitationRepo ports.InvitationRepository
	userRepo       ports.UserRepository
	emailSender    ports.EmailSender
	inviteBaseURL  string
	tokenTTL       time.Duration
	featureStore   ports.ProjectFeatureStore
	boardRepo      ports.BoardRepository
	taskRepo       ports.TaskRepository
}

func NewInvitationUseCase(projectRepo ports.ProjectRepository, invitationRepo ports.InvitationRepository, userRepo ports.UserRepository, emailSender ports.EmailSender, inviteBaseURL string, tokenTTL time.Duration) *InvitationUseCase {
	if tokenTTL <= 0 {
		tokenTTL = 72 * time.Hour
	}
	return &InvitationUseCase{
		projectRepo:    projectRepo,
		invitationRepo: invitationRepo,
		userRepo:       userRepo,
		emailSender:    emailSender,
		inviteBaseURL:  strings.TrimSpace(inviteBaseURL),
		tokenTTL:       tokenTTL,
	}
}

func (uc *InvitationUseCase) SetFeatureStore(store ports.ProjectFeatureStore) {
	if uc == nil {
		return
	}
	uc.featureStore = store
}

func (uc *InvitationUseCase) SetHierarchyRepositories(boardRepo ports.BoardRepository, taskRepo ports.TaskRepository) {
	if uc == nil {
		return
	}
	uc.boardRepo = boardRepo
	uc.taskRepo = taskRepo
}

func (uc *InvitationUseCase) InviteUser(
	ctx context.Context,
	projectID uuid.UUID,
	inviterID uuid.UUID,
	email string,
	accessRights map[string]interface{},
	requestedProjectIDs []uuid.UUID,
	includeAllNestedProjects bool,
) error {
	if projectID == uuid.Nil || inviterID == uuid.Nil {
		return domain.ErrInvalidInput
	}
	trimmedEmail, err := normalizeEmail(email)
	if err != nil {
		return err
	}
	if uc.projectRepo == nil || uc.invitationRepo == nil || uc.userRepo == nil || uc.emailSender == nil {
		return domain.ErrInternal
	}

	project, err := uc.projectRepo.GetByID(ctx, projectID, inviterID)
	if err != nil {
		return err
	}
	if project.UserID != inviterID {
		return domain.ErrForbidden
	}

	inviteeID, err := uc.userRepo.GetUserIDByEmail(ctx, trimmedEmail)
	if err != nil {
		return err
	}
	if inviteeID == project.UserID {
		return domain.ErrInvalidInput
	}

	targetProjectIDs, err := uc.resolveInvitationProjectScope(ctx, projectID, inviterID, requestedProjectIDs, includeAllNestedProjects)
	if err != nil {
		return err
	}

	pendingProjectIDs := make([]uuid.UUID, 0, len(targetProjectIDs))
	for _, targetProjectID := range targetProjectIDs {
		if err := uc.invitationRepo.UpsertInvitation(ctx, inviteeID, inviterID, targetProjectID, accessRights); err != nil {
			if errors.Is(err, domain.ErrAlreadyExists) {
				continue
			}
			return err
		}
		pendingProjectIDs = append(pendingProjectIDs, targetProjectID)
	}
	if len(pendingProjectIDs) == 0 {
		return domain.ErrAlreadyExists
	}

	token, err := generateToken(32)
	if err != nil {
		return domain.ErrInternal
	}

	now := time.Now().UTC()
	expiresAt := now.Add(uc.tokenTTL)
	record := &domain.InvitationToken{
		ID:               uuid.New(),
		InviteeID:        inviteeID,
		InviterID:        inviterID,
		ProjectID:        projectID,
		TargetProjectIDs: pendingProjectIDs,
		Token:            token,
		CreatedAt:        now,
		ExpiresAt:        expiresAt,
	}

	if err := uc.invitationRepo.DeleteTokens(ctx, inviteeID, inviterID, projectID); err != nil {
		return err
	}
	if err := uc.invitationRepo.CreateToken(ctx, record); err != nil {
		return err
	}

	inviteLink := buildInviteLink(uc.inviteBaseURL, token)
	subject := fmt.Sprintf("Invitation to project %s", project.Title)
	body := buildInviteEmailBody(project.Title, inviteLink, token, expiresAt)

	if err := uc.emailSender.Send(ctx, trimmedEmail, subject, body); err != nil {
		_ = uc.invitationRepo.DeleteTokens(ctx, inviteeID, inviterID, projectID)
		return err
	}
	return nil
}

func (uc *InvitationUseCase) ConfirmInvitation(ctx context.Context, token string, userID uuid.UUID) (*domain.Project, error) {
	if userID == uuid.Nil || strings.TrimSpace(token) == "" {
		return nil, domain.ErrInvalidInput
	}
	if uc.invitationRepo == nil || uc.projectRepo == nil {
		return nil, domain.ErrInternal
	}

	confirmedAt := time.Now().UTC()
	record, err := uc.invitationRepo.ConfirmInvitation(ctx, strings.TrimSpace(token), userID, confirmedAt)
	if err != nil {
		return nil, err
	}

	project, err := uc.projectRepo.GetByID(ctx, record.ProjectID, userID)
	if err != nil {
		return nil, err
	}
	for _, projectID := range dedupeProjectIDs(record.ScopeProjectIDs()) {
		syncProjectFeatures(ctx, uc.featureStore, projectID)
	}
	return project, nil
}

func (uc *InvitationUseCase) resolveInvitationProjectScope(
	ctx context.Context,
	rootProjectID uuid.UUID,
	inviterID uuid.UUID,
	requestedProjectIDs []uuid.UUID,
	includeAllNestedProjects bool,
) ([]uuid.UUID, error) {
	scope := []uuid.UUID{rootProjectID}
	if len(requestedProjectIDs) == 0 && !includeAllNestedProjects {
		return scope, nil
	}
	if uc.boardRepo == nil || uc.taskRepo == nil || uc.projectRepo == nil {
		return nil, domain.ErrInternal
	}

	nestedProjectIDs, err := uc.collectAccessibleNestedProjectIDs(ctx, rootProjectID, inviterID)
	if err != nil {
		return nil, err
	}
	if includeAllNestedProjects {
		return dedupeProjectIDs(append(scope, nestedProjectIDs...)), nil
	}

	allowedNested := make(map[uuid.UUID]struct{}, len(nestedProjectIDs))
	for _, nestedProjectID := range nestedProjectIDs {
		allowedNested[nestedProjectID] = struct{}{}
	}

	for _, requestedProjectID := range requestedProjectIDs {
		if requestedProjectID == uuid.Nil || requestedProjectID == rootProjectID {
			continue
		}
		if _, ok := allowedNested[requestedProjectID]; !ok {
			return nil, domain.ErrInvalidInput
		}
		scope = append(scope, requestedProjectID)
	}

	return dedupeProjectIDs(scope), nil
}

func (uc *InvitationUseCase) collectAccessibleNestedProjectIDs(
	ctx context.Context,
	rootProjectID uuid.UUID,
	inviterID uuid.UUID,
) ([]uuid.UUID, error) {
	queue := []uuid.UUID{rootProjectID}
	visited := map[uuid.UUID]struct{}{rootProjectID: {}}
	nestedProjectIDs := make([]uuid.UUID, 0)

	for len(queue) > 0 {
		projectID := queue[0]
		queue = queue[1:]

		boards, err := uc.boardRepo.ListBoardsByProject(ctx, projectID, inviterID)
		if err != nil {
			if projectID != rootProjectID && isInaccessibleProjectScopeError(err) {
				continue
			}
			return nil, err
		}

		candidateProjectIDs := make([]uuid.UUID, 0)
		seenCandidates := make(map[uuid.UUID]struct{})
		for _, board := range boards {
			tasks, err := uc.taskRepo.ListTasksByBoard(ctx, board.ID, projectID, inviterID)
			if err != nil {
				if projectID != rootProjectID && isInaccessibleProjectScopeError(err) {
					continue
				}
				return nil, err
			}
			for _, task := range tasks {
				if task == nil || task.SubProjectID == nil {
					continue
				}
				subProjectID := *task.SubProjectID
				if subProjectID == uuid.Nil {
					continue
				}
				if _, ok := visited[subProjectID]; ok {
					continue
				}
				if _, ok := seenCandidates[subProjectID]; ok {
					continue
				}
				seenCandidates[subProjectID] = struct{}{}
				candidateProjectIDs = append(candidateProjectIDs, subProjectID)
			}
		}

		if len(candidateProjectIDs) == 0 {
			continue
		}

		loadedProjects, err := loadProjectsByIDs(ctx, uc.projectRepo, nil, candidateProjectIDs, inviterID)
		if err != nil {
			return nil, err
		}
		for _, candidateProjectID := range candidateProjectIDs {
			project, ok := loadedProjects[candidateProjectID]
			if !ok || project == nil {
				continue
			}
			visited[candidateProjectID] = struct{}{}
			nestedProjectIDs = append(nestedProjectIDs, candidateProjectID)
			queue = append(queue, candidateProjectID)
		}
	}

	return nestedProjectIDs, nil
}

func normalizeEmail(value string) (string, error) {
	trimmed := strings.TrimSpace(value)
	if trimmed == "" {
		return "", domain.ErrInvalidInput
	}
	addr, err := mail.ParseAddress(trimmed)
	if err != nil {
		return "", domain.ErrInvalidInput
	}
	return strings.ToLower(strings.TrimSpace(addr.Address)), nil
}

func generateToken(size int) (string, error) {
	if size <= 0 {
		return "", domain.ErrInvalidInput
	}
	buf := make([]byte, size)
	if _, err := rand.Read(buf); err != nil {
		return "", err
	}
	return base64.RawURLEncoding.EncodeToString(buf), nil
}

func buildInviteLink(baseURL string, token string) string {
	if baseURL == "" {
		return ""
	}
	base := strings.TrimRight(baseURL, "/")
	sep := "?"
	if strings.Contains(base, "?") {
		sep = "&"
	}
	return fmt.Sprintf("%s%stoken=%s", base, sep, token)
}

func buildInviteEmailBody(projectTitle, inviteLink, token string, expiresAt time.Time) string {
	safeProjectTitle := html.EscapeString(projectTitle)
	safeInviteLink := html.EscapeString(inviteLink)
	safeToken := html.EscapeString(token)
	expiresAtText := html.EscapeString(expiresAt.Format(time.RFC3339))

	lines := []string{
		`<div style="font-family:Arial,sans-serif;line-height:1.5;color:#1a1a1a;">`,
		fmt.Sprintf(`<p>You have been invited to project "<strong>%s</strong>".</p>`, safeProjectTitle),
	}
	if safeInviteLink != "" {
		lines = append(lines,
			fmt.Sprintf(`<p><a href="%s" style="display:inline-block;padding:12px 20px;background:#2f67ff;color:#ffffff;text-decoration:none;border-radius:8px;font-weight:600;">Confirm invitation</a></p>`, safeInviteLink),
			fmt.Sprintf(`<p>If the button does not work, copy and open this full link manually:<br><a href="%s">%s</a></p>`, safeInviteLink, safeInviteLink),
		)
	}
	lines = append(lines,
		fmt.Sprintf(`<p>Token: <code>%s</code></p>`, safeToken),
		fmt.Sprintf(`<p>This invite expires at %s</p>`, expiresAtText),
		`</div>`,
	)
	return strings.Join(lines, "\n")
}
