package http

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log/slog"
	"net/http"
	"os"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/go-chi/chi/v5"
	"github.com/google/uuid"
	metricsadapter "project-service-main/internal/adapters/metrics"
	wsadapter "project-service-main/internal/adapters/websocket"
	"project-service-main/internal/app"
	"project-service-main/internal/domain"
	"project-service-main/internal/moderation"
)

const (
	maxRequestBodyBytes       = 1 << 20
	moderationWaitTimeout     = 3 * time.Second
	moderationPollInterval    = 300 * time.Millisecond
	moderationWaitHTTPMessage = "moderation wait failed"
	taskRawVisibilityTTL      = 30 * time.Second
)

// ProjectHandler handles project-related HTTP requests.
type ProjectHandler struct {
	uc                        *app.ProjectUseCase
	dwh                       *app.DWHUseCase
	ac                        *app.ArchitectureUseCase
	nc                        *app.NotificationUseCase
	bc                        *app.BoardUseCase
	cc                        *app.ColumnUseCase
	tc                        *app.TaskUseCase
	ic                        *app.InvitationUseCase
	access                    *app.AccessUseCase
	chatLinks                 *app.ChatLinkUseCase
	autoChats                 *app.AutoChatUseCase
	userChats                 *app.UserChatUseCase
	globalUserChats           *app.GlobalUserChatUseCase
	wsHub                     *wsadapter.Hub
	wsTokens                  *wsadapter.TokenManager
	accessSessionValidator    AccessSessionValidator
	moderation                moderation.Publisher
	chatUserProfiles          ChatUserProfileLookup
	userChatInviteBaseURL     string
	allowedOrigins            []string
	wsInternalToken           string
	notificationInternalToken string
	metrics                   *metricsadapter.ProjectMetrics
	pendingModerationMu       sync.RWMutex
	pendingModeration         map[uuid.UUID]map[uuid.UUID]int
	taskRawVisibilityMu       sync.Mutex
	taskRawVisibility         map[uuid.UUID]map[uuid.UUID]time.Time
}

type CreateProjectRequest struct {
	UserID                string                 `json:"-" swaggerignore:"true"`
	TemplateID            *string                `json:"template_id,omitempty"`
	Title                 string                 `json:"title"`
	Comment               *string                `json:"comment,omitempty"`
	BoardStyle            map[string]interface{} `json:"board_style,omitempty"`
	Status                map[string]interface{} `json:"status,omitempty"`
	Favorite              *bool                  `json:"favorite,omitempty"`
	VisibleForRoles       []string               `json:"visible_for_roles,omitempty"`
	TaskReminderFrequency *string                `json:"task_reminder_frequency,omitempty"`
	TaskReminderNextSend  *time.Time             `json:"task_reminder_next_send,omitempty"`
}

type UpdateProjectRequest struct {
	UserID                string                  `json:"-" swaggerignore:"true"`
	Title                 *string                 `json:"title,omitempty"`
	Comment               *string                 `json:"comment,omitempty"`
	BoardStyle            *map[string]interface{} `json:"board_style,omitempty"`
	Status                *map[string]interface{} `json:"status,omitempty"`
	Favorite              *bool                   `json:"favorite,omitempty"`
	VisibleForRoles       []string                `json:"visible_for_roles,omitempty"`
	TaskReminderFrequency *string                 `json:"task_reminder_frequency,omitempty"`
	TaskReminderNextSend  *time.Time              `json:"task_reminder_next_send,omitempty"`
}

type ReorderProjectsRequest struct {
	UserID     string   `json:"-" swaggerignore:"true"`
	ProjectIDs []string `json:"project_ids"`
}

type ListProjectsResponse struct {
	Projects []*domain.Project `json:"projects"`
	Total    int               `json:"total"`
}

type EditableProjectResponse struct {
	Raw      *domain.Project `json:"raw"`
	SafeMode *domain.Project `json:"safe_mode"`
}

type AvatarResponse struct {
	AvatarURL               string `json:"avatar_url"`
	AvatarNeedsBlur         bool   `json:"avatar_needs_blur"`
	AvatarModerationPending bool   `json:"avatar_moderation_pending"`
}

type InviteProjectRequest struct {
	UserID                   string                 `json:"-" swaggerignore:"true"`
	Email                    string                 `json:"email"`
	AccessRights             map[string]interface{} `json:"access_rights,omitempty"`
	ProjectIDs               []string               `json:"project_ids,omitempty"`
	IncludeAllNestedProjects bool                   `json:"include_all_nested_projects,omitempty"`
}

type ConfirmInvitationRequest struct {
	UserID string `json:"-" swaggerignore:"true"`
	Token  string `json:"token"`
}

type CreateBoardRequest struct {
	UserID        string                 `json:"-" swaggerignore:"true"`
	Title         *string                `json:"title,omitempty"`
	Comment       *string                `json:"comment,omitempty"`
	Status        map[string]interface{} `json:"status,omitempty"`
	ParentID      *string                `json:"parent_id,omitempty"`
	BoardStyle    map[string]interface{} `json:"board_style,omitempty"`
	PersonalStyle map[string]interface{} `json:"personal_style,omitempty"`
	TemplateID    *string                `json:"template_id,omitempty"`
	BoardType     *string                `json:"board_type,omitempty"`
}

type UpdateBoardRequest struct {
	UserID        string                  `json:"-" swaggerignore:"true"`
	Title         *string                 `json:"title,omitempty"`
	Comment       *string                 `json:"comment,omitempty"`
	Status        *map[string]interface{} `json:"status,omitempty"`
	ParentID      *string                 `json:"parent_id,omitempty"`
	BoardStyle    *map[string]interface{} `json:"board_style,omitempty"`
	PersonalStyle *map[string]interface{} `json:"personal_style,omitempty"`
	BoardType     *string                 `json:"board_type,omitempty"`
}

type ReorderBoardsRequest struct {
	UserID   string   `json:"-" swaggerignore:"true"`
	BoardIDs []string `json:"board_ids"`
}

type ListBoardsResponse struct {
	Boards []*domain.Board `json:"boards"`
	Total  int             `json:"total"`
}

type EditableBoardResponse struct {
	Raw      *domain.Board `json:"raw"`
	SafeMode *domain.Board `json:"safe_mode"`
}

type CreateColumnRequest struct {
	UserID          string                 `json:"-" swaggerignore:"true"`
	Title           *string                `json:"title,omitempty"`
	Comment         *string                `json:"comment,omitempty"`
	Color           map[string]interface{} `json:"color,omitempty"`
	Status          map[string]interface{} `json:"status,omitempty"`
	VisibleForRoles []string               `json:"visible_for_roles,omitempty"`
	TemplateID      *string                `json:"template_id,omitempty"`
	GroupKey        *string                `json:"group_key,omitempty"`
}

type UpdateColumnRequest struct {
	UserID          string                  `json:"-" swaggerignore:"true"`
	Title           *string                 `json:"title,omitempty"`
	Comment         *string                 `json:"comment,omitempty"`
	Color           *map[string]interface{} `json:"color,omitempty"`
	Status          *map[string]interface{} `json:"status,omitempty"`
	VisibleForRoles []string                `json:"visible_for_roles,omitempty"`
}

type ReorderColumnsRequest struct {
	UserID    string   `json:"-" swaggerignore:"true"`
	GroupKey  *string  `json:"group_key,omitempty"`
	ColumnIDs []string `json:"column_ids"`
}

type ListColumnsResponse struct {
	Columns []*domain.Column `json:"columns"`
	Total   int              `json:"total"`
}

type EditableColumnResponse struct {
	Raw      *domain.Column `json:"raw"`
	SafeMode *domain.Column `json:"safe_mode"`
}

type CreateTaskRequest struct {
	UserID          string                 `json:"-" swaggerignore:"true"`
	ColumnID        string                 `json:"column_id"`
	SubProjectID    *string                `json:"sub_project_id,omitempty"`
	StartDate       *string                `json:"start_date,omitempty"`
	EndDate         *string                `json:"end_date,omitempty"`
	Title           string                 `json:"title"`
	Description     *string                `json:"description,omitempty"`
	Comment         *string                `json:"comment,omitempty"`
	Priority        *string                `json:"priority,omitempty"`
	Sprint          map[string]interface{} `json:"sprint,omitempty"`
	Difficulty      *string                `json:"difficulty,omitempty"`
	ColorIndication *string                `json:"color_indication,omitempty"`
	VisibleForRoles []string               `json:"visible_for_roles,omitempty"`
	ParentTaskIDs   []string               `json:"parent_task_ids,omitempty"`
	Status          map[string]interface{} `json:"status,omitempty"`
	Style           map[string]interface{} `json:"style,omitempty"`
	Assignees       []string               `json:"assignees,omitempty"`
	AssigneesImg    []string               `json:"assignees_img,omitempty"`
	Reviewers       []string               `json:"reviewers,omitempty"`
	Links           []string               `json:"links,omitempty"`
	Favorite        *bool                  `json:"favorite,omitempty"`
	Done            *bool                  `json:"done,omitempty"`
}

type UpdateTaskRequest struct {
	UserID          string                  `json:"-" swaggerignore:"true"`
	SubProjectID    *string                 `json:"sub_project_id,omitempty"`
	StartDate       *string                 `json:"start_date,omitempty"`
	EndDate         *string                 `json:"end_date,omitempty"`
	Title           *string                 `json:"title,omitempty"`
	Description     *string                 `json:"description,omitempty"`
	Comment         *string                 `json:"comment,omitempty"`
	Priority        *string                 `json:"priority,omitempty"`
	Sprint          *map[string]interface{} `json:"sprint,omitempty"`
	Difficulty      *string                 `json:"difficulty,omitempty"`
	ColorIndication *string                 `json:"color_indication,omitempty"`
	VisibleForRoles []string                `json:"visible_for_roles,omitempty"`
	ParentTaskIDs   []string                `json:"parent_task_ids,omitempty"`
	Status          *map[string]interface{} `json:"status,omitempty"`
	Style           *map[string]interface{} `json:"style,omitempty"`
	Assignees       []string                `json:"assignees,omitempty"`
	AssigneesImg    []string                `json:"assignees_img,omitempty"`
	Reviewers       []string                `json:"reviewers,omitempty"`
	Links           []string                `json:"links,omitempty"`
	Favorite        *bool                   `json:"favorite,omitempty"`
	Done            *bool                   `json:"done,omitempty"`
}

type CreateTaskSubProjectRequest struct {
	UserID          string                 `json:"-" swaggerignore:"true"`
	Title           *string                `json:"title,omitempty"`
	Comment         *string                `json:"comment,omitempty"`
	BoardStyle      map[string]interface{} `json:"board_style,omitempty"`
	VisibleForRoles []string               `json:"visible_for_roles,omitempty"`
}

type TaskAnalysisAspectRequest struct {
	Status  string  `json:"status"`
	Rating  *int64  `json:"rating,omitempty"`
	Comment *string `json:"comment,omitempty"`
}

type UpsertTaskAnalysisRequest struct {
	UserID          string                     `json:"-" swaggerignore:"true"`
	TaskIDs         []string                   `json:"task_ids,omitempty"`
	IncludeSubtasks bool                       `json:"include_subtasks,omitempty"`
	Kano            *TaskAnalysisAspectRequest `json:"kano,omitempty"`
	Moscow          *TaskAnalysisAspectRequest `json:"moscow,omitempty"`
}

type MoveTaskRequest struct {
	UserID     string   `json:"-" swaggerignore:"true"`
	ToColumnID string   `json:"to_column_id"`
	OrderedIDs []string `json:"ordered_ids,omitempty"`
	Position   *int     `json:"position,omitempty"`
}

type SearchTasksRequest struct {
	UserID     string   `json:"-" swaggerignore:"true"`
	Query      *string  `json:"query,omitempty"`
	Mode       *string  `json:"mode,omitempty"`
	ColumnID   *string  `json:"column_id,omitempty"`
	ColumnIDs  []string `json:"column_ids,omitempty"`
	Priority   *string  `json:"priority,omitempty"`
	SprintID   *string  `json:"sprint_id,omitempty"`
	AssigneeID *string  `json:"assignee_id,omitempty"`
	ReviewerID *string  `json:"reviewer_id,omitempty"`
	Favorite   *bool    `json:"favorite,omitempty"`
	Done       *bool    `json:"done,omitempty"`
	Limit      *int     `json:"limit,omitempty"`
	Offset     *int     `json:"offset,omitempty"`
}

type ListTasksResponse struct {
	Tasks []*domain.Task `json:"tasks"`
	Total int            `json:"total"`
}

type EditableTaskResponse struct {
	Raw      *domain.Task `json:"raw"`
	SafeMode *domain.Task `json:"safe_mode"`
}

type CreateProjectTemplateRequest struct {
	UserID      string   `json:"-" swaggerignore:"true"`
	Name        string   `json:"name"`
	Description *string  `json:"description,omitempty"`
	Comment     *string  `json:"comment,omitempty"`
	WhoCanUse   []string `json:"who_can_use,omitempty"`
}

type ListProjectTemplatesResponse struct {
	Templates []*domain.ProjectTemplate `json:"templates"`
	Total     int                       `json:"total"`
}

type ListRecommendedProjectTemplatesResponse struct {
	Templates []*app.RecommendedProjectTemplate `json:"templates"`
	Total     int                               `json:"total"`
}

type RecommendProjectTemplatesRequest struct {
	Title                   *string                `json:"title,omitempty"`
	Comment                 *string                `json:"comment,omitempty"`
	BoardStyle              map[string]interface{} `json:"board_style,omitempty"`
	Status                  map[string]interface{} `json:"status,omitempty"`
	VisibleForRoles         []string               `json:"visible_for_roles,omitempty"`
	TaskReminderFrequency   *string                `json:"task_reminder_frequency,omitempty"`
	ArchitectureLayers      []string               `json:"architecture_layers,omitempty"`
	ArchitectureSourceTypes []string               `json:"architecture_source_types,omitempty"`
	Limit                   *int                   `json:"limit,omitempty"`
}

type DWHInsightsResponse struct {
	Insight *app.DWHProjectInsights `json:"insight"`
}

type ListDWHQualityHintsResponse struct {
	Hints []*app.DWHQualityHint `json:"hints"`
	Total int                   `json:"total"`
}

type DWHBootstrapRequest struct {
	Force bool `json:"force,omitempty"`
}

type DWHBootstrapResponse struct {
	Result *app.DWHBootstrapResult `json:"result"`
}

type CreateBoardTemplateRequest struct {
	UserID      string   `json:"-" swaggerignore:"true"`
	Name        string   `json:"name"`
	Description *string  `json:"description,omitempty"`
	Comment     *string  `json:"comment,omitempty"`
	WhoCanUse   []string `json:"who_can_use,omitempty"`
}

type ListBoardTemplatesResponse struct {
	Templates []*domain.BoardTemplate `json:"templates"`
	Total     int                     `json:"total"`
}

type ListRecommendedBoardTemplatesResponse struct {
	Templates []*app.RecommendedBoardTemplate `json:"templates"`
	Total     int                             `json:"total"`
}

type RecommendBoardTemplatesRequest struct {
	Title         *string                `json:"title,omitempty"`
	Comment       *string                `json:"comment,omitempty"`
	Status        map[string]interface{} `json:"status,omitempty"`
	BoardStyle    map[string]interface{} `json:"board_style,omitempty"`
	PersonalStyle map[string]interface{} `json:"personal_style,omitempty"`
	BoardType     *string                `json:"board_type,omitempty"`
	Limit         *int                   `json:"limit,omitempty"`
}

type CreateColumnTemplateRequest struct {
	UserID      string   `json:"-" swaggerignore:"true"`
	Name        string   `json:"name"`
	Description *string  `json:"description,omitempty"`
	Comment     *string  `json:"comment,omitempty"`
	WhoCanUse   []string `json:"who_can_use,omitempty"`
}

type ListColumnTemplatesResponse struct {
	Templates []*domain.ColumnTemplate `json:"templates"`
	Total     int                      `json:"total"`
}

type ListRecommendedColumnTemplatesResponse struct {
	Templates []*app.RecommendedColumnTemplate `json:"templates"`
	Total     int                              `json:"total"`
}

type RecommendColumnTemplatesRequest struct {
	Title           *string                `json:"title,omitempty"`
	Comment         *string                `json:"comment,omitempty"`
	Color           map[string]interface{} `json:"color,omitempty"`
	Status          map[string]interface{} `json:"status,omitempty"`
	VisibleForRoles []string               `json:"visible_for_roles,omitempty"`
	Limit           *int                   `json:"limit,omitempty"`
}

type DuplicateColumnRequest struct {
	UserID   string  `json:"-" swaggerignore:"true"`
	Title    *string `json:"title,omitempty"`
	GroupKey *string `json:"group_key,omitempty"`
}

type errorResponse struct {
	Error string `json:"error"`
}

func NewProjectHandler(
	uc *app.ProjectUseCase,
	dwh *app.DWHUseCase,
	ac *app.ArchitectureUseCase,
	nc *app.NotificationUseCase,
	bc *app.BoardUseCase,
	cc *app.ColumnUseCase,
	tc *app.TaskUseCase,
	ic *app.InvitationUseCase,
	access *app.AccessUseCase,
	chatLinks *app.ChatLinkUseCase,
	autoChats *app.AutoChatUseCase,
	userChats *app.UserChatUseCase,
	globalUserChats *app.GlobalUserChatUseCase,
	wsHub *wsadapter.Hub,
	wsTokens *wsadapter.TokenManager,
	accessSessionValidator AccessSessionValidator,
	moderationPublisher moderation.Publisher,
	chatUserProfiles ChatUserProfileLookup,
	userChatInviteBaseURL string,
	allowedOrigins []string,
	wsInternalToken string,
	notificationInternalToken string,
	metrics *metricsadapter.ProjectMetrics,
) *ProjectHandler {
	return &ProjectHandler{
		uc:                        uc,
		dwh:                       dwh,
		ac:                        ac,
		nc:                        nc,
		bc:                        bc,
		cc:                        cc,
		tc:                        tc,
		ic:                        ic,
		access:                    access,
		chatLinks:                 chatLinks,
		autoChats:                 autoChats,
		userChats:                 userChats,
		globalUserChats:           globalUserChats,
		wsHub:                     wsHub,
		wsTokens:                  wsTokens,
		accessSessionValidator:    accessSessionValidator,
		moderation:                moderationPublisher,
		chatUserProfiles:          chatUserProfiles,
		userChatInviteBaseURL:     strings.TrimSpace(userChatInviteBaseURL),
		allowedOrigins:            normalizeOrigins(allowedOrigins),
		wsInternalToken:           strings.TrimSpace(wsInternalToken),
		notificationInternalToken: strings.TrimSpace(notificationInternalToken),
		metrics:                   metrics,
	}
}

func (h *ProjectHandler) ChatRoutes() http.Handler {
	r := chi.NewRouter()
	r.Get("/user/people", h.ListGlobalUserChatPeople)
	r.Get("/user/people/{userID}", h.GetGlobalUserChatPerson)
	r.Get("/user/recent", h.ListRecentGlobalUserChats)
	r.Post("/user", h.OpenGlobalDirectUserChat)
	r.Get("/user/self-invite", h.GetGlobalUserChatSelfInvite)
	r.Post("/user/invitations/resolve", h.ResolveGlobalUserChatInvite)
	r.Post("/user/{chatID}/token", h.IssueUserChatToken)
	return r
}

func (h *ProjectHandler) Routes() http.Handler {
	r := chi.NewRouter()
	r.Get("/", h.ListProjects)
	r.Post("/", h.CreateProject)
	r.Put("/reorder", h.ReorderProjects)
	r.Get("/architecture/layers", h.ListArchitectureLayers)
	r.Post("/architecture/layers", h.CreateArchitectureLayer)
	r.Put("/architecture/layers/{layerID}", h.UpdateArchitectureLayer)
	r.Delete("/architecture/layers/{layerID}", h.DeleteArchitectureLayer)
	r.Post("/{id}/templates", h.CreateProjectTemplate)
	r.Get("/templates", h.ListProjectTemplates)
	r.Post("/templates/recommended", h.RecommendProjectTemplates)
	r.Get("/{id}/templates/recommended", h.ListRecommendedProjectTemplates)
	r.Get("/{id}/dwh/insights", h.GetDWHInsights)
	r.Get("/{id}/dwh/quality-hints", h.ListDWHQualityHints)
	r.Post("/{id}/dwh/bootstrap", h.BootstrapDWHWorkflow)
	r.Get("/templates/{templateID}", h.GetProjectTemplate)
	r.Delete("/templates/{templateID}", h.DeleteProjectTemplate)
	r.Get("/{id}", h.GetProject)
	r.Get("/{id}/edit", h.GetProjectEditContent)
	r.Put("/{id}", h.UpdateProject)
	r.Get("/{id}/architecture/entries", h.ListArchitectureEntries)
	r.Put("/{id}/architecture/entries/{entryID}", h.UpdateArchitectureEntry)
	r.Delete("/{id}/architecture/entries/{entryID}", h.DeleteArchitectureEntry)
	r.Post("/{id}/avatar", h.UploadProjectAvatar)
	r.Get("/{id}/avatar", h.GetProjectAvatar)
	r.Delete("/{id}/avatar", h.DeleteProjectAvatar)
	r.Post("/{id}/invitations", h.InviteProjectUser)
	r.Post("/invitations/confirm", h.ConfirmProjectInvitation)
	r.Post("/internal/chats/token/validate", h.ValidateChatToken)
	r.Get("/internal/notifications/candidates", h.ListNotificationCandidates)
	r.Post("/{id}/ws/token", h.IssueProjectWSToken)
	r.Get("/{id}/ws", h.ServeProjectWS)
	r.Delete("/{id}", h.DeleteProject)
	r.Get("/{id}/files", h.ListProjectFiles)
	r.Post("/{id}/files", h.UploadFile)
	r.Get("/files/{fileID}", h.DownloadFile)
	r.Delete("/files/{fileID}", h.DeleteFile)
	r.Get("/{id}/boards", h.ListBoards)
	r.Post("/{id}/boards", h.CreateBoard)
	r.Put("/{id}/boards/reorder", h.ReorderBoards)
	r.Get("/{id}/boards/{boardID}", h.GetBoard)
	r.Get("/{id}/boards/{boardID}/edit", h.GetBoardEditContent)
	r.Put("/{id}/boards/{boardID}", h.UpdateBoard)
	r.Delete("/{id}/boards/{boardID}", h.DeleteBoard)
	r.Post("/{id}/boards/{boardID}/ws/token", h.IssueBoardWSToken)
	r.Get("/{id}/boards/{boardID}/ws", h.ServeBoardWS)
	r.Post("/{id}/chats", h.CreateChatLink)
	r.Get("/{id}/chats", h.ListChatLinks)
	r.Post("/{id}/chats/{chatID}/token", h.IssueChatToken)
	r.Get("/{id}/user-chats/interlocutors", h.ListUserChatInterlocutors)
	r.Post("/{id}/user-chats/direct", h.OpenDirectUserChat)
	r.Get("/{id}/user-chats/self-invite", h.GetUserChatSelfInvite)
	r.Post("/{id}/user-chats/invitations/resolve", h.ResolveUserChatInvite)
	r.Get("/{id}/users", h.ListProjectUsers)
	r.Get("/{id}/users/{userID}", h.GetProjectUser)
	r.Get("/{id}/boards/{boardID}/columns", h.ListColumns)
	r.Post("/{id}/boards/{boardID}/columns", h.CreateColumn)
	r.Put("/{id}/boards/{boardID}/columns/reorder", h.ReorderColumns)
	r.Get("/{id}/boards/{boardID}/columns/{columnID}", h.GetColumn)
	r.Get("/{id}/boards/{boardID}/columns/{columnID}/edit", h.GetColumnEditContent)
	r.Put("/{id}/boards/{boardID}/columns/{columnID}", h.UpdateColumn)
	r.Delete("/{id}/boards/{boardID}/columns/{columnID}", h.DeleteColumn)
	r.Post("/{id}/boards/{boardID}/columns/{columnID}/duplicate", h.DuplicateColumn)
	r.Post("/{id}/boards/{boardID}/tasks/search", h.SearchTasks)
	r.Post("/{id}/boards/{boardID}/tasks", h.CreateTask)
	r.Get("/{id}/boards/{boardID}/tasks/{taskID}", h.GetTask)
	r.Get("/{id}/boards/{boardID}/tasks/{taskID}/edit", h.GetTaskEditContent)
	r.Get("/{id}/boards/{boardID}/tasks/{taskID}/architecture/entries", h.ListTaskArchitectureEntries)
	r.Post("/{id}/boards/{boardID}/tasks/{taskID}/architecture/entries", h.CreateTaskArchitectureEntry)
	r.Get("/{id}/boards/{boardID}/tasks/{taskID}/analysis", h.GetTaskAnalysis)
	r.Put("/{id}/boards/{boardID}/tasks/{taskID}", h.UpdateTask)
	r.Put("/{id}/boards/{boardID}/tasks/{taskID}/analysis", h.UpsertTaskAnalysis)
	r.Delete("/{id}/boards/{boardID}/tasks/{taskID}", h.DeleteTask)
	r.Post("/{id}/boards/{boardID}/tasks/{taskID}/move", h.MoveTask)
	r.Post("/{id}/boards/{boardID}/tasks/{taskID}/subproject", h.CreateTaskSubProject)
	r.Get("/{id}/boards/{boardID}/tasks/{taskID}/files", h.ListTaskFiles)
	r.Post("/{id}/boards/{boardID}/tasks/{taskID}/files", h.UploadTaskFile)
	r.Get("/boards/tasks/files/{fileID}", h.DownloadTaskFile)
	r.Delete("/boards/tasks/files/{fileID}", h.DeleteTaskFile)
	r.Get("/{id}/boards/{boardID}/files", h.ListBoardFiles)
	r.Post("/{id}/boards/{boardID}/files", h.UploadBoardFile)
	r.Get("/boards/files/{fileID}", h.DownloadBoardFile)
	r.Delete("/boards/files/{fileID}", h.DeleteBoardFile)
	r.Post("/{id}/boards/{boardID}/templates", h.CreateBoardTemplate)
	r.Post("/{id}/boards/templates/recommended", h.RecommendBoardTemplates)
	r.Get("/{id}/boards/{boardID}/templates/recommended", h.ListRecommendedBoardTemplates)
	r.Get("/boards/templates", h.ListBoardTemplates)
	r.Get("/boards/templates/{templateID}", h.GetBoardTemplate)
	r.Delete("/boards/templates/{templateID}", h.DeleteBoardTemplate)
	r.Post("/{id}/boards/{boardID}/columns/{columnID}/templates", h.CreateColumnTemplate)
	r.Post("/{id}/boards/{boardID}/columns/templates/recommended", h.RecommendColumnTemplates)
	r.Get("/{id}/boards/{boardID}/columns/{columnID}/templates/recommended", h.ListRecommendedColumnTemplates)
	r.Get("/boards/columns/templates", h.ListColumnTemplates)
	r.Get("/boards/columns/templates/{templateID}", h.GetColumnTemplate)
	r.Delete("/boards/columns/templates/{templateID}", h.DeleteColumnTemplate)
	return r
}

// CreateProject godoc
// @Summary Create new project
// @Description Creates a project with user ID, title and optional metadata
// @Tags projects
// @Accept  json
// @Produce  json
// @Param project body CreateProjectRequest true "Project request"
// @Success 201 {object} domain.Project
// @Failure 400 {object} errorResponse
// @Failure 409 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects [post]
func (h *ProjectHandler) CreateProject(w http.ResponseWriter, r *http.Request) {
	var req CreateProjectRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}

	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	templateID, err := parseOptionalUUID(req.TemplateID)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTemplateIDParam.Error())
		return
	}

	project, err := h.uc.CreateProject(r.Context(), app.CreateProjectInput{
		UserID:                userID,
		TemplateID:            templateID,
		Title:                 req.Title,
		Comment:               req.Comment,
		BoardStyle:            req.BoardStyle,
		Status:                req.Status,
		Favorite:              req.Favorite,
		VisibleForRoles:       req.VisibleForRoles,
		TaskReminderFrequency: req.TaskReminderFrequency,
		TaskReminderNextSend:  req.TaskReminderNextSend,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	safeMode := requestSafeMode(r)
	h.enqueueProjectModeration(r.Context(), project.ID, project.Title, project.Comment, "create")
	if safeMode {
		project, err = h.waitForProjectModeration(r.Context(), project.ID, userID, project)
		if err != nil {
			writeError(w, http.StatusInternalServerError, moderationWaitHTTPMessage)
			return
		}
	}
	applySafeModeProject(project, safeMode)

	writeJSON(w, http.StatusCreated, project)
}

// ListProjects godoc
// @Summary List projects
// @Description Returns list of projects for a user
// @Tags projects
// @Produce  json
// @Success 200 {object} ListProjectsResponse
// @Failure 400 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects [get]
func (h *ProjectHandler) ListProjects(w http.ResponseWriter, r *http.Request) {
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	projects, err := h.uc.ListProjects(r.Context(), userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	applySafeModeProjects(projects, requestSafeMode(r))

	writeJSON(w, http.StatusOK, ListProjectsResponse{Projects: projects, Total: len(projects)})
}

// GetProject godoc
// @Summary Get project by id
// @Description Returns detailed project information
// @Tags projects
// @Produce  json
// @Param id path string true "Project ID"
// @Success 200 {object} domain.Project
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id} [get]
func (h *ProjectHandler) GetProject(w http.ResponseWriter, r *http.Request) {
	id, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	project, err := h.uc.GetProject(r.Context(), id, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	safeMode := requestSafeMode(r)
	if safeMode {
		project, err = h.waitForProjectModeration(r.Context(), id, userID, project)
		if err != nil {
			status, message := mapError(err)
			writeError(w, status, message)
			return
		}
	}
	applySafeModeProject(project, safeMode)

	h.emitEvent(id, uuid.Nil, id, userID, "project.updated", nil)
	writeJSON(w, http.StatusOK, project)
}

// GetProjectEditContent godoc
// @Summary Get project edit content
// @Description Returns raw and safe-mode project content for edit forms
// @Tags projects
// @Produce  json
// @Param id path string true "Project ID"
// @Success 200 {object} EditableProjectResponse
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/edit [get]
func (h *ProjectHandler) GetProjectEditContent(w http.ResponseWriter, r *http.Request) {
	id, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	project, err := h.uc.GetProject(r.Context(), id, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusOK, newEditableProjectResponse(project))
}

// UpdateProject godoc
// @Summary Update project
// @Description Updates project fields
// @Tags projects
// @Accept  json
// @Produce  json
// @Param id path string true "Project ID"
// @Param project body UpdateProjectRequest true "Project update"
// @Success 200 {object} domain.Project
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id} [put]
func (h *ProjectHandler) UpdateProject(w http.ResponseWriter, r *http.Request) {
	id, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}

	var req UpdateProjectRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}
	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	safeMode := requestSafeMode(r)
	var currentProject *domain.Project

	// Guard against accidental raw overwrite:
	// when client works in safe mode, it may echo already-moderated values from GET response
	// back into PUT payload while changing unrelated fields.
	if safeMode && (req.Title != nil || req.Comment != nil) {
		current, getErr := h.uc.GetProject(r.Context(), id, userID)
		if getErr != nil {
			status, message := mapError(getErr)
			writeError(w, status, message)
			return
		}
		currentProject = current
		if shouldIgnoreSafeModeTitleUpdate(current, req.Title) {
			req.Title = nil
		}
		if shouldIgnoreSafeModeCommentUpdate(current, req.Comment) {
			req.Comment = nil
		}
	}
	if req.Title == nil &&
		req.Comment == nil &&
		req.BoardStyle == nil &&
		req.Status == nil &&
		req.VisibleForRoles == nil &&
		req.TaskReminderFrequency == nil &&
		req.TaskReminderNextSend == nil &&
		req.Favorite == nil {
		if currentProject == nil {
			current, getErr := h.uc.GetProject(r.Context(), id, userID)
			if getErr != nil {
				status, message := mapError(getErr)
				writeError(w, status, message)
				return
			}
			currentProject = current
		}
		applySafeModeProject(currentProject, safeMode)
		writeJSON(w, http.StatusOK, currentProject)
		return
	}

	var visibleRoles *[]string
	if req.VisibleForRoles != nil {
		visibleRoles = &req.VisibleForRoles
	}

	project, err := h.uc.UpdateProject(r.Context(), app.UpdateProjectInput{
		ID:                    id,
		UserID:                userID,
		Title:                 req.Title,
		Comment:               req.Comment,
		BoardStyle:            req.BoardStyle,
		Status:                req.Status,
		Favorite:              req.Favorite,
		VisibleForRoles:       visibleRoles,
		TaskReminderFrequency: req.TaskReminderFrequency,
		TaskReminderNextSend:  req.TaskReminderNextSend,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	if req.Title != nil || req.Comment != nil {
		h.enqueueProjectModeration(r.Context(), project.ID, project.Title, project.Comment, "update")
		if safeMode {
			project, err = h.waitForProjectModeration(r.Context(), project.ID, userID, project)
			if err != nil {
				writeError(w, http.StatusInternalServerError, moderationWaitHTTPMessage)
				return
			}
		}
	}
	applySafeModeProject(project, safeMode)

	writeJSON(w, http.StatusOK, project)
}

func shouldIgnoreSafeModeTitleUpdate(current *domain.Project, incoming *string) bool {
	if current == nil || incoming == nil || current.TitleModerated == nil {
		return false
	}
	moderated := strings.TrimSpace(*current.TitleModerated)
	if moderated == "" {
		return false
	}
	return strings.TrimSpace(*incoming) == moderated && strings.TrimSpace(current.Title) != moderated
}

func shouldIgnoreSafeModeCommentUpdate(current *domain.Project, incoming *string) bool {
	if current == nil || incoming == nil || current.CommentModerated == nil || current.Comment == nil {
		return false
	}
	moderated := strings.TrimSpace(*current.CommentModerated)
	return strings.TrimSpace(*incoming) == moderated && strings.TrimSpace(*current.Comment) != moderated
}

func shouldIgnoreSafeModeTaskTitleUpdate(current *domain.Task, incoming *string) bool {
	if current == nil || incoming == nil || current.TitleModerated == nil {
		return false
	}
	moderated := strings.TrimSpace(*current.TitleModerated)
	if moderated == "" {
		return false
	}
	return strings.TrimSpace(*incoming) == moderated && strings.TrimSpace(current.Title) != moderated
}

func shouldIgnoreSafeModeTaskDescriptionUpdate(current *domain.Task, incoming *string) bool {
	if current == nil || incoming == nil || current.DescriptionModerated == nil || current.Description == nil {
		return false
	}
	moderated := strings.TrimSpace(*current.DescriptionModerated)
	return strings.TrimSpace(*incoming) == moderated && strings.TrimSpace(*current.Description) != moderated
}

func shouldIgnoreSafeModeTaskCommentUpdate(current *domain.Task, incoming *string) bool {
	if current == nil || incoming == nil || current.CommentModerated == nil || current.Comment == nil {
		return false
	}
	moderated := strings.TrimSpace(*current.CommentModerated)
	return strings.TrimSpace(*incoming) == moderated && strings.TrimSpace(*current.Comment) != moderated
}

func isTaskUpdateRequestEmpty(req UpdateTaskRequest, subProjectSet bool, startDateSet bool, endDateSet bool) bool {
	return req.Title == nil &&
		req.Description == nil &&
		req.Comment == nil &&
		req.Priority == nil &&
		req.Sprint == nil &&
		req.Difficulty == nil &&
		req.ColorIndication == nil &&
		req.VisibleForRoles == nil &&
		req.ParentTaskIDs == nil &&
		req.Status == nil &&
		req.Style == nil &&
		req.Assignees == nil &&
		req.AssigneesImg == nil &&
		req.Reviewers == nil &&
		req.Links == nil &&
		req.Favorite == nil &&
		req.Done == nil &&
		!subProjectSet &&
		!startDateSet &&
		!endDateSet
}

// InviteProjectUser godoc
// @Summary Invite user to project
// @Description Sends an invitation to a user via email for the root project and optionally selected or all nested projects
// @Tags projects
// @Accept  json
// @Produce  json
// @Param id path string true "Project ID"
// @Param invitation body InviteProjectRequest true "Invitation request"
// @Success 204 {string} string "No Content"
// @Failure 400 {object} errorResponse
// @Failure 403 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 409 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/invitations [post]
func (h *ProjectHandler) InviteProjectUser(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}

	var req InviteProjectRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}

	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	if h.ic == nil {
		writeError(w, http.StatusInternalServerError, domain.ErrInternal.Error())
		return
	}

	requestedProjectIDs, err := parseUUIDList(req.ProjectIDs)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidInput.Error())
		return
	}

	if err := h.ic.InviteUser(
		r.Context(),
		projectID,
		userID,
		req.Email,
		req.AccessRights,
		requestedProjectIDs,
		req.IncludeAllNestedProjects,
	); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	w.WriteHeader(http.StatusNoContent)
}

// ConfirmProjectInvitation godoc
// @Summary Confirm project invitation
// @Description Confirms invitation token and adds user to project
// @Tags projects
// @Accept  json
// @Produce  json
// @Param confirmation body ConfirmInvitationRequest true "Confirmation request"
// @Success 200 {object} domain.Project
// @Failure 400 {object} errorResponse
// @Failure 403 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 409 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/invitations/confirm [post]
func (h *ProjectHandler) ConfirmProjectInvitation(w http.ResponseWriter, r *http.Request) {
	var req ConfirmInvitationRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}
	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	if h.ic == nil {
		writeError(w, http.StatusInternalServerError, domain.ErrInternal.Error())
		return
	}

	project, err := h.ic.ConfirmInvitation(r.Context(), req.Token, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	h.emitUserEvent(userID, project.ID, uuid.Nil, project.ID, userID, "project.updated", map[string]interface{}{
		"source": "invitation.confirmed",
	})
	writeJSON(w, http.StatusOK, project)
}

// UploadProjectAvatar godoc
// @Summary Upload project avatar
// @Description Uploads a project avatar image
// @Tags projects
// @Accept multipart/form-data
// @Produce  json
// @Param id path string true "Project ID"
// @Param file formData file true "Avatar"
// @Success 200 {object} AvatarResponse
// @Failure 400 {object} errorResponse
// @Failure 403 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 409 {object} errorResponse
// @Failure 413 {object} errorResponse
// @Failure 415 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/avatar [post]
func (h *ProjectHandler) UploadProjectAvatar(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	r.Body = http.MaxBytesReader(w, r.Body, app.MaxUploadRequestBytes)
	reader, err := r.MultipartReader()
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidMultipartData.Error())
		return
	}

	var tempPath string
	var fileName string
	var sniff []byte
	var size int64

	for {
		part, err := reader.NextPart()
		if err == io.EOF {
			break
		}
		if err != nil {
			writeError(w, http.StatusBadRequest, domain.ErrInvalidMultipartData.Error())
			return
		}
		if part.FileName() == "" {
			part.Close()
			continue
		}
		if tempPath != "" {
			part.Close()
			writeError(w, http.StatusBadRequest, domain.ErrMultipleFilesNotSupported.Error())
			return
		}

		fileName = part.FileName()
		tempFile, err := os.CreateTemp("", "project-avatar-*")
		if err != nil {
			writeError(w, http.StatusInternalServerError, domain.ErrInternal.Error())
			return
		}

		buf := make([]byte, 512)
		readBytes, readErr := io.ReadFull(part, buf)
		if readErr != nil && readErr != io.ErrUnexpectedEOF && readErr != io.EOF {
			_ = tempFile.Close()
			_ = os.Remove(tempFile.Name())
			part.Close()
			writeError(w, http.StatusBadRequest, domain.ErrInvalidFileData.Error())
			return
		}
		sniff = buf[:readBytes]

		multiReader := io.MultiReader(bytes.NewReader(sniff), part)
		written, err := copyWithLimit(tempFile, multiReader, app.MaxFileSizeBytes)
		part.Close()
		if err != nil {
			_ = tempFile.Close()
			_ = os.Remove(tempFile.Name())
			status, message := mapError(err)
			writeError(w, status, message)
			return
		}
		if err := tempFile.Close(); err != nil {
			_ = os.Remove(tempFile.Name())
			writeError(w, http.StatusInternalServerError, domain.ErrInternal.Error())
			return
		}

		tempPath = tempFile.Name()
		size = written
	}

	if tempPath == "" {
		writeError(w, http.StatusBadRequest, domain.ErrFileRequired.Error())
		return
	}
	defer os.Remove(tempPath)

	if err := h.uc.UploadAvatar(r.Context(), app.AvatarUploadInput{
		ProjectID: projectID,
		UserID:    userID,
		TempPath:  tempPath,
		FileName:  fileName,
		Size:      size,
		Sniff:     sniff,
	}); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	project, err := h.uc.GetProject(r.Context(), projectID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	if project.AvatarModerationPending && project.AvatarModerationHash != nil {
		h.enqueueProjectAvatarModeration(r.Context(), projectID, project.AvatarModerationHash, "upload")
		if requestSafeMode(r) {
			project, err = h.waitForProjectAvatarModeration(r.Context(), projectID, userID, project)
			if err != nil {
				status, message := mapError(err)
				writeError(w, status, message)
				return
			}
		}
	}

	avatarURL := fmt.Sprintf("/projects/%s/avatar", projectID)
	if project.AvatarURL != nil && strings.TrimSpace(*project.AvatarURL) != "" {
		avatarURL = *project.AvatarURL
	}
	h.emitEvent(projectID, uuid.Nil, projectID, userID, "project.avatar.updated", nil)
	writeJSON(w, http.StatusOK, AvatarResponse{
		AvatarURL:               avatarURL,
		AvatarNeedsBlur:         project.AvatarNeedsBlur,
		AvatarModerationPending: project.AvatarModerationPending,
	})
}

// GetProjectAvatar godoc
// @Summary Get project avatar
// @Description Streams project avatar image
// @Tags projects
// @Produce image/jpeg
// @Param id path string true "Project ID"
// @Success 200 {file} file
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/avatar [get]
func (h *ProjectHandler) GetProjectAvatar(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	fileType, reader, err := h.uc.OpenAvatar(r.Context(), projectID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	defer reader.Close()

	ext := extensionForMIME(fileType)
	filename := "avatar"
	if ext != "" {
		filename += ext
	}
	w.Header().Set("Content-Type", fileType)
	w.Header().Set("Content-Disposition", fmt.Sprintf("inline; filename=\"%s\"", filename))
	w.Header().Set("X-Content-Type-Options", "nosniff")
	w.Header().Set("Cache-Control", "no-store")
	w.WriteHeader(http.StatusOK)

	_, _ = io.Copy(w, reader)
}

// DeleteProjectAvatar godoc
// @Summary Delete project avatar
// @Description Deletes project avatar image
// @Tags projects
// @Param id path string true "Project ID"
// @Success 204 {string} string "No Content"
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/avatar [delete]
func (h *ProjectHandler) DeleteProjectAvatar(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	if err := requireDeleteAccess(r); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	if err := h.uc.DeleteAvatar(r.Context(), projectID, userID); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	h.emitEvent(projectID, uuid.Nil, projectID, userID, "project.avatar.deleted", nil)
	w.WriteHeader(http.StatusNoContent)
}

// DeleteProject godoc
// @Summary Delete project
// @Description Soft deletes a project
// @Tags projects
// @Param id path string true "Project ID"
// @Success 204 {string} string "No Content"
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id} [delete]
func (h *ProjectHandler) DeleteProject(w http.ResponseWriter, r *http.Request) {
	id, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	if err := requireDeleteAccess(r); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	if err := h.uc.DeleteProject(r.Context(), id, userID); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	h.emitUserEvent(userID, id, uuid.Nil, id, userID, "project.deleted", map[string]interface{}{
		"scope": "viewer",
	})
	w.WriteHeader(http.StatusNoContent)
}

// ReorderProjects godoc
// @Summary Reorder projects
// @Description Updates ordering of projects for a user
// @Tags projects
// @Accept  json
// @Param reorder body ReorderProjectsRequest true "Project order"
// @Success 204 {string} string "No Content"
// @Failure 400 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/reorder [put]
func (h *ProjectHandler) ReorderProjects(w http.ResponseWriter, r *http.Request) {
	var req ReorderProjectsRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}
	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	if len(req.ProjectIDs) == 0 {
		writeError(w, http.StatusBadRequest, domain.ErrProjectIDsRequired.Error())
		return
	}

	orderedIDs := make([]uuid.UUID, 0, len(req.ProjectIDs))
	for _, rawID := range req.ProjectIDs {
		id, err := uuid.Parse(rawID)
		if err != nil {
			writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
			return
		}
		orderedIDs = append(orderedIDs, id)
	}

	if err := h.uc.ReorderProjects(r.Context(), userID, orderedIDs); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	w.WriteHeader(http.StatusNoContent)
}

// ListProjectFiles godoc
// @Summary List project files
// @Description Returns metadata for files in a project
// @Tags projects
// @Produce  json
// @Param id path string true "Project ID"
// @Success 200 {array} domain.ProjectFile
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/files [get]
func (h *ProjectHandler) ListProjectFiles(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	files, err := h.uc.ListFiles(r.Context(), projectID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	if requestSafeMode(r) {
		files, err = h.waitForProjectFilesModeration(r.Context(), projectID, userID, files)
		if err != nil {
			status, message := mapError(err)
			writeError(w, status, message)
			return
		}
	}

	writeJSON(w, http.StatusOK, files)
}

// UploadFile godoc
// @Summary Upload project file
// @Description Uploads a file, validates it, and stores compressed. Allowed: jpg, jpeg, png, heic, heif, pdf, svg, zip.
// @Tags projects
// @Accept multipart/form-data
// @Produce  json
// @Param id path string true "Project ID"
// @Param file formData file true "File"
// @Success 200 {object} domain.ProjectFile
// @Failure 400 {object} errorResponse
// @Failure 403 {object} errorResponse
// @Failure 409 {object} errorResponse
// @Failure 413 {object} errorResponse
// @Failure 415 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/files [post]
func (h *ProjectHandler) UploadFile(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	r.Body = http.MaxBytesReader(w, r.Body, app.MaxUploadRequestBytes)
	reader, err := r.MultipartReader()
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidMultipartData.Error())
		return
	}

	var tempPath string
	var fileName string
	var sniff []byte
	var size int64

	for {
		part, err := reader.NextPart()
		if err == io.EOF {
			break
		}
		if err != nil {
			writeError(w, http.StatusBadRequest, domain.ErrInvalidMultipartData.Error())
			return
		}
		if part.FileName() == "" {
			part.Close()
			continue
		}
		if tempPath != "" {
			part.Close()
			writeError(w, http.StatusBadRequest, domain.ErrMultipleFilesNotSupported.Error())
			return
		}

		fileName = part.FileName()
		tempFile, err := os.CreateTemp("", "project-upload-*")
		if err != nil {
			writeError(w, http.StatusInternalServerError, domain.ErrInternal.Error())
			return
		}

		buf := make([]byte, 512)
		readBytes, readErr := io.ReadFull(part, buf)
		if readErr != nil && readErr != io.ErrUnexpectedEOF && readErr != io.EOF {
			_ = tempFile.Close()
			_ = os.Remove(tempFile.Name())
			part.Close()
			writeError(w, http.StatusBadRequest, domain.ErrInvalidFileData.Error())
			return
		}
		sniff = buf[:readBytes]

		multiReader := io.MultiReader(bytes.NewReader(sniff), part)
		written, err := copyWithLimit(tempFile, multiReader, app.MaxFileSizeBytes)
		part.Close()
		if err != nil {
			_ = tempFile.Close()
			_ = os.Remove(tempFile.Name())
			status, message := mapError(err)
			writeError(w, status, message)
			return
		}
		if err := tempFile.Close(); err != nil {
			_ = os.Remove(tempFile.Name())
			writeError(w, http.StatusInternalServerError, domain.ErrInternal.Error())
			return
		}

		tempPath = tempFile.Name()
		size = written
	}

	if tempPath == "" {
		writeError(w, http.StatusBadRequest, domain.ErrFileRequired.Error())
		return
	}
	defer os.Remove(tempPath)

	file, err := h.uc.UploadFile(r.Context(), app.FileUploadInput{
		ProjectID: projectID,
		UserID:    userID,
		TempPath:  tempPath,
		FileName:  fileName,
		Size:      size,
		Sniff:     sniff,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	if file.ModerationPending && file.ModerationHash != nil {
		h.enqueueProjectFileModeration(r.Context(), file.ID, file.ModerationHash, "upload")
		if requestSafeMode(r) {
			file, err = h.waitForProjectFileModeration(r.Context(), projectID, userID, file)
			if err != nil {
				status, message := mapError(err)
				writeError(w, status, message)
				return
			}
		}
	}

	writeJSON(w, http.StatusOK, file)
}

// DownloadFile godoc
// @Summary Download project file
// @Description Downloads and decompresses a stored project file
// @Tags projects
// @Produce application/octet-stream
// @Param fileID path string true "File ID"
// @Success 200 {string} string "file stream"
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/files/{fileID} [get]
func (h *ProjectHandler) DownloadFile(w http.ResponseWriter, r *http.Request) {
	fileID, err := parseUUIDParam(chi.URLParam(r, "fileID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidFileID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	file, reader, err := h.uc.OpenFile(r.Context(), fileID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	defer reader.Close()

	filename := downloadFileName(file)
	w.Header().Set("Content-Type", "application/octet-stream")
	w.Header().Set("Content-Disposition", fmt.Sprintf("attachment; filename=\"%s\"", filename))
	w.Header().Set("X-Content-Type-Options", "nosniff")
	w.Header().Set("Cache-Control", "no-store")
	w.WriteHeader(http.StatusOK)

	_, _ = io.Copy(w, reader)
}

// DeleteFile godoc
// @Summary Delete project file
// @Description Deletes project file metadata and stored content
// @Tags projects
// @Param fileID path string true "File ID"
// @Success 204 {string} string "No Content"
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/files/{fileID} [delete]
func (h *ProjectHandler) DeleteFile(w http.ResponseWriter, r *http.Request) {
	fileID, err := parseUUIDParam(chi.URLParam(r, "fileID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidFileID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	if err := requireDeleteAccess(r); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	if err := h.uc.DeleteFile(r.Context(), fileID, userID); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	w.WriteHeader(http.StatusNoContent)
}

// ListBoards godoc
// @Summary List boards
// @Description Returns list of boards for a project
// @Tags boards
// @Produce  json
// @Param id path string true "Project ID"
// @Success 200 {object} ListBoardsResponse
// @Failure 400 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards [get]
func (h *ProjectHandler) ListBoards(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	boards, err := h.bc.ListBoards(r.Context(), projectID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	applySafeModeBoards(boards, requestSafeMode(r))

	writeJSON(w, http.StatusOK, ListBoardsResponse{Boards: boards, Total: len(boards)})
}

// CreateBoard godoc
// @Summary Create board
// @Description Creates a board for a project, optionally from template
// @Tags boards
// @Accept  json
// @Produce  json
// @Param id path string true "Project ID"
// @Param board body CreateBoardRequest true "Board request"
// @Success 201 {object} domain.Board
// @Failure 400 {object} errorResponse
// @Failure 409 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards [post]
func (h *ProjectHandler) CreateBoard(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}

	var req CreateBoardRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}

	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	templateID, err := parseOptionalUUID(req.TemplateID)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTemplateIDParam.Error())
		return
	}
	parentID, err := parseOptionalUUID(req.ParentID)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidParentID.Error())
		return
	}

	if templateID == nil {
		if req.Title == nil {
			writeError(w, http.StatusBadRequest, domain.ErrTitleRequired.Error())
			return
		}
		board, err := h.bc.CreateBoard(r.Context(), app.CreateBoardInput{
			ProjectID:     projectID,
			UserID:        userID,
			Title:         *req.Title,
			Comment:       req.Comment,
			Status:        req.Status,
			ParentID:      parentID,
			BoardStyle:    req.BoardStyle,
			PersonalStyle: req.PersonalStyle,
			BoardType:     req.BoardType,
		})
		if err != nil {
			status, message := mapError(err)
			writeError(w, status, message)
			return
		}
		safeMode := requestSafeMode(r)
		h.enqueueBoardModeration(r.Context(), board.ID, board.Title, board.Comment, "create")
		if safeMode {
			board, err = h.waitForBoardModeration(r.Context(), projectID, board.ID, userID, board)
			if err != nil {
				writeError(w, http.StatusInternalServerError, moderationWaitHTTPMessage)
				return
			}
		}
		applySafeModeBoard(board, safeMode)
		h.emitEvent(projectID, board.ID, board.ID, userID, "board.created", nil)
		writeJSON(w, http.StatusCreated, board)
		return
	}

	board, err := h.bc.CreateBoardFromTemplate(r.Context(), app.CreateBoardFromTemplateInput{
		ProjectID:     projectID,
		UserID:        userID,
		TemplateID:    *templateID,
		Title:         req.Title,
		Comment:       req.Comment,
		Status:        toStatusPointer(req.Status),
		ParentID:      parentID,
		BoardStyle:    toStylePointer(req.BoardStyle),
		PersonalStyle: toStylePointer(req.PersonalStyle),
		BoardType:     req.BoardType,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	safeMode := requestSafeMode(r)
	h.enqueueBoardModeration(r.Context(), board.ID, board.Title, board.Comment, "create")
	if safeMode {
		board, err = h.waitForBoardModeration(r.Context(), projectID, board.ID, userID, board)
		if err != nil {
			writeError(w, http.StatusInternalServerError, moderationWaitHTTPMessage)
			return
		}
	}
	applySafeModeBoard(board, safeMode)

	h.emitEvent(projectID, board.ID, board.ID, userID, "board.created", nil)
	writeJSON(w, http.StatusCreated, board)
}

// GetBoard godoc
// @Summary Get board
// @Description Returns board details
// @Tags boards
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Success 200 {object} domain.Board
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID} [get]
func (h *ProjectHandler) GetBoard(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	board, err := h.bc.GetBoard(r.Context(), boardID, projectID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	safeMode := requestSafeMode(r)
	if safeMode {
		board, err = h.waitForBoardModeration(r.Context(), projectID, boardID, userID, board)
		if err != nil {
			status, message := mapError(err)
			writeError(w, status, message)
			return
		}
	}
	applySafeModeBoard(board, safeMode)

	h.emitEvent(projectID, boardID, boardID, userID, "board.updated", nil)
	writeJSON(w, http.StatusOK, board)
}

// GetBoardEditContent godoc
// @Summary Get board edit content
// @Description Returns raw and safe-mode board content for edit forms
// @Tags boards
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Success 200 {object} EditableBoardResponse
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/edit [get]
func (h *ProjectHandler) GetBoardEditContent(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	board, err := h.bc.GetBoard(r.Context(), boardID, projectID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusOK, newEditableBoardResponse(board))
}

// UpdateBoard godoc
// @Summary Update board
// @Description Updates board fields
// @Tags boards
// @Accept  json
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param board body UpdateBoardRequest true "Board update"
// @Success 200 {object} domain.Board
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID} [put]
func (h *ProjectHandler) UpdateBoard(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}

	var req UpdateBoardRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}
	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	parentID, err := parseOptionalUUID(req.ParentID)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidParentID.Error())
		return
	}

	board, err := h.bc.UpdateBoard(r.Context(), app.UpdateBoardInput{
		ID:            boardID,
		ProjectID:     projectID,
		UserID:        userID,
		Title:         req.Title,
		Comment:       req.Comment,
		Status:        req.Status,
		ParentID:      parentID,
		BoardStyle:    req.BoardStyle,
		PersonalStyle: req.PersonalStyle,
		BoardType:     req.BoardType,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	safeMode := requestSafeMode(r)
	if req.Title != nil || req.Comment != nil {
		h.enqueueBoardModeration(r.Context(), board.ID, board.Title, board.Comment, "update")
		if safeMode {
			board, err = h.waitForBoardModeration(r.Context(), projectID, board.ID, userID, board)
			if err != nil {
				writeError(w, http.StatusInternalServerError, moderationWaitHTTPMessage)
				return
			}
		}
	}
	applySafeModeBoard(board, safeMode)

	writeJSON(w, http.StatusOK, board)
}

// DeleteBoard godoc
// @Summary Delete board
// @Description Deletes board (soft delete)
// @Tags boards
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Success 204 {string} string "No Content"
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID} [delete]
func (h *ProjectHandler) DeleteBoard(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	if err := requireDeleteAccess(r); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	if err := h.bc.DeleteBoard(r.Context(), boardID, projectID, userID); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	h.emitEvent(projectID, boardID, boardID, userID, "board.deleted", nil)
	w.WriteHeader(http.StatusNoContent)
}

// ReorderBoards godoc
// @Summary Reorder boards
// @Description Updates ordering of boards within a project
// @Tags boards
// @Accept  json
// @Produce  json
// @Param id path string true "Project ID"
// @Param reorder body ReorderBoardsRequest true "Reorder request"
// @Success 204 {string} string "No Content"
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/reorder [put]
func (h *ProjectHandler) ReorderBoards(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}

	var req ReorderBoardsRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}

	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	orderedIDs, err := parseUUIDList(req.BoardIDs)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardIDs.Error())
		return
	}

	if err := h.bc.ReorderBoards(r.Context(), app.ReorderBoardsInput{
		ProjectID: projectID,
		UserID:    userID,
		BoardIDs:  orderedIDs,
	}); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	h.emitEvent(projectID, uuid.Nil, uuid.Nil, userID, "board.reordered", map[string]interface{}{
		"board_ids": req.BoardIDs,
	})
	w.WriteHeader(http.StatusNoContent)
}

// ListBoardFiles godoc
// @Summary List board files
// @Description Returns files attached to a board
// @Tags boards
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Success 200 {object} []domain.BoardFile
// @Failure 400 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/files [get]
func (h *ProjectHandler) ListBoardFiles(w http.ResponseWriter, r *http.Request) {
	_, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	files, err := h.bc.ListBoardFiles(r.Context(), boardID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	if requestSafeMode(r) {
		files, err = h.waitForBoardFilesModeration(r.Context(), boardID, userID, files)
		if err != nil {
			status, message := mapError(err)
			writeError(w, status, message)
			return
		}
	}

	writeJSON(w, http.StatusOK, files)
}

// UploadBoardFile godoc
// @Summary Upload board file
// @Description Uploads a file, validates it, and stores compressed for a board
// @Tags boards
// @Accept multipart/form-data
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param file formData file true "File"
// @Success 200 {object} domain.BoardFile
// @Failure 400 {object} errorResponse
// @Failure 403 {object} errorResponse
// @Failure 409 {object} errorResponse
// @Failure 413 {object} errorResponse
// @Failure 415 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/files [post]
func (h *ProjectHandler) UploadBoardFile(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	r.Body = http.MaxBytesReader(w, r.Body, app.MaxUploadRequestBytes)
	reader, err := r.MultipartReader()
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidMultipartData.Error())
		return
	}

	var tempPath string
	var fileName string
	var sniff []byte
	var size int64

	for {
		part, err := reader.NextPart()
		if err == io.EOF {
			break
		}
		if err != nil {
			writeError(w, http.StatusBadRequest, domain.ErrInvalidMultipartData.Error())
			return
		}
		if part.FileName() == "" {
			part.Close()
			continue
		}
		if tempPath != "" {
			part.Close()
			writeError(w, http.StatusBadRequest, domain.ErrMultipleFilesNotSupported.Error())
			return
		}

		fileName = part.FileName()
		tempFile, err := os.CreateTemp("", "board-upload-*")
		if err != nil {
			writeError(w, http.StatusInternalServerError, domain.ErrInternal.Error())
			return
		}

		buf := make([]byte, 512)
		readBytes, readErr := io.ReadFull(part, buf)
		if readErr != nil && readErr != io.ErrUnexpectedEOF && readErr != io.EOF {
			_ = tempFile.Close()
			_ = os.Remove(tempFile.Name())
			part.Close()
			writeError(w, http.StatusBadRequest, domain.ErrInvalidFileData.Error())
			return
		}
		sniff = buf[:readBytes]

		multiReader := io.MultiReader(bytes.NewReader(sniff), part)
		written, err := copyWithLimit(tempFile, multiReader, app.MaxFileSizeBytes)
		part.Close()
		if err != nil {
			_ = tempFile.Close()
			_ = os.Remove(tempFile.Name())
			status, message := mapError(err)
			writeError(w, status, message)
			return
		}
		if err := tempFile.Close(); err != nil {
			_ = os.Remove(tempFile.Name())
			writeError(w, http.StatusInternalServerError, domain.ErrInternal.Error())
			return
		}

		tempPath = tempFile.Name()
		size = written
	}

	if tempPath == "" {
		writeError(w, http.StatusBadRequest, domain.ErrFileRequired.Error())
		return
	}
	defer os.Remove(tempPath)

	file, err := h.bc.UploadBoardFile(r.Context(), app.BoardFileUploadInput{
		BoardID:   boardID,
		ProjectID: projectID,
		UserID:    userID,
		TempPath:  tempPath,
		FileName:  fileName,
		Size:      size,
		Sniff:     sniff,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	if file.ModerationPending && file.ModerationHash != nil {
		h.enqueueBoardFileModeration(r.Context(), file.ID, file.ModerationHash, "upload")
		if requestSafeMode(r) {
			file, err = h.waitForBoardFileModeration(r.Context(), boardID, userID, file)
			if err != nil {
				status, message := mapError(err)
				writeError(w, status, message)
				return
			}
		}
	}

	writeJSON(w, http.StatusOK, file)
}

// DownloadBoardFile godoc
// @Summary Download board file
// @Description Downloads and decompresses a stored board file
// @Tags boards
// @Produce application/octet-stream
// @Param fileID path string true "File ID"
// @Success 200 {string} string "file stream"
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/boards/files/{fileID} [get]
func (h *ProjectHandler) DownloadBoardFile(w http.ResponseWriter, r *http.Request) {
	fileID, err := parseUUIDParam(chi.URLParam(r, "fileID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidFileID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	file, reader, err := h.bc.OpenBoardFile(r.Context(), fileID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	defer reader.Close()

	filename := downloadBoardFileName(file)
	w.Header().Set("Content-Type", "application/octet-stream")
	w.Header().Set("Content-Disposition", fmt.Sprintf("attachment; filename=\"%s\"", filename))
	w.Header().Set("X-Content-Type-Options", "nosniff")
	w.Header().Set("Cache-Control", "no-store")
	w.WriteHeader(http.StatusOK)

	_, _ = io.Copy(w, reader)
}

// DeleteBoardFile godoc
// @Summary Delete board file
// @Description Deletes board file metadata and stored content
// @Tags boards
// @Param fileID path string true "File ID"
// @Success 204 {string} string "No Content"
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/boards/files/{fileID} [delete]
func (h *ProjectHandler) DeleteBoardFile(w http.ResponseWriter, r *http.Request) {
	fileID, err := parseUUIDParam(chi.URLParam(r, "fileID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidFileID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	if err := requireDeleteAccess(r); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	if err := h.bc.DeleteBoardFile(r.Context(), fileID, userID); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	w.WriteHeader(http.StatusNoContent)
}

// CreateProjectTemplate godoc
// @Summary Create project template
// @Description Creates a template from a project
// @Tags projects
// @Accept json
// @Produce json
// @Param id path string true "Project ID"
// @Param template body CreateProjectTemplateRequest true "Template request"
// @Success 201 {object} domain.ProjectTemplate
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/templates [post]
func (h *ProjectHandler) CreateProjectTemplate(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}

	var req CreateProjectTemplateRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}

	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	whoCanUse, err := parseUUIDList(req.WhoCanUse)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidWhoCanUse.Error())
		return
	}

	template, err := h.uc.CreateTemplateFromProject(r.Context(), app.CreateProjectTemplateInput{
		ProjectID:   projectID,
		UserID:      userID,
		Name:        req.Name,
		Description: req.Description,
		Comment:     req.Comment,
		WhoCanUse:   whoCanUse,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusCreated, template)
}

// ListProjectTemplates godoc
// @Summary List project templates
// @Description Returns project templates accessible to a user
// @Tags projects
// @Produce json
// @Success 200 {object} ListProjectTemplatesResponse
// @Failure 400 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/templates [get]
func (h *ProjectHandler) ListProjectTemplates(w http.ResponseWriter, r *http.Request) {
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	templates, err := h.uc.ListTemplates(r.Context(), userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusOK, ListProjectTemplatesResponse{Templates: templates, Total: len(templates)})
}

// GetProjectTemplate godoc
// @Summary Get project template
// @Description Returns project template details
// @Tags projects
// @Produce json
// @Param templateID path string true "Template ID"
// @Success 200 {object} domain.ProjectTemplate
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/templates/{templateID} [get]
func (h *ProjectHandler) GetProjectTemplate(w http.ResponseWriter, r *http.Request) {
	templateID, err := parseUUIDParam(chi.URLParam(r, "templateID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTemplateID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	template, err := h.uc.GetTemplate(r.Context(), templateID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusOK, template)
}

// ListRecommendedProjectTemplates godoc
// @Summary List recommended project templates
// @Description Returns project templates ranked by similarity with the current project
// @Tags projects
// @Produce json
// @Param id path string true "Project ID"
// @Param limit query int false "Limit"
// @Success 200 {object} ListRecommendedProjectTemplatesResponse
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/templates/recommended [get]
func (h *ProjectHandler) ListRecommendedProjectTemplates(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	limit := 0
	if raw := strings.TrimSpace(r.URL.Query().Get("limit")); raw != "" {
		limit, err = strconv.Atoi(raw)
		if err != nil {
			writeError(w, http.StatusBadRequest, domain.ErrInvalidInput.Error())
			return
		}
	}

	templates, err := h.uc.ListRecommendedTemplates(r.Context(), projectID, userID, limit)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusOK, ListRecommendedProjectTemplatesResponse{Templates: templates, Total: len(templates)})
}

// RecommendProjectTemplates godoc
// @Summary Recommend project templates for a draft project
// @Description Returns project templates ranked by similarity with the intended project context, without requiring an existing project
// @Tags projects
// @Accept json
// @Produce json
// @Param request body RecommendProjectTemplatesRequest true "Draft project context"
// @Success 200 {object} ListRecommendedProjectTemplatesResponse
// @Failure 400 {object} errorResponse
// @Failure 401 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/templates/recommended [post]
func (h *ProjectHandler) RecommendProjectTemplates(w http.ResponseWriter, r *http.Request) {
	var req RecommendProjectTemplatesRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}

	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	limit := 0
	if req.Limit != nil {
		limit = *req.Limit
	}

	templates, err := h.uc.ListRecommendedTemplatesFromDraft(r.Context(), app.RecommendProjectTemplatesInput{
		UserID:                  userID,
		Title:                   req.Title,
		Comment:                 req.Comment,
		BoardStyle:              req.BoardStyle,
		Status:                  req.Status,
		VisibleForRoles:         req.VisibleForRoles,
		TaskReminderFrequency:   req.TaskReminderFrequency,
		ArchitectureLayers:      req.ArchitectureLayers,
		ArchitectureSourceTypes: req.ArchitectureSourceTypes,
		Limit:                   limit,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusOK, ListRecommendedProjectTemplatesResponse{Templates: templates, Total: len(templates)})
}

// DeleteProjectTemplate godoc
// @Summary Delete project template
// @Description Deletes project template created by user
// @Tags projects
// @Param templateID path string true "Template ID"
// @Success 204 {string} string "No Content"
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/templates/{templateID} [delete]
func (h *ProjectHandler) DeleteProjectTemplate(w http.ResponseWriter, r *http.Request) {
	templateID, err := parseUUIDParam(chi.URLParam(r, "templateID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTemplateID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	if err := requireDeleteAccess(r); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	if err := h.uc.DeleteTemplate(r.Context(), templateID, userID); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	w.WriteHeader(http.StatusNoContent)
}

// CreateBoardTemplate godoc
// @Summary Create board template
// @Description Creates a template from a board
// @Tags boards
// @Accept json
// @Produce json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param template body CreateBoardTemplateRequest true "Template request"
// @Success 201 {object} domain.BoardTemplate
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/templates [post]
func (h *ProjectHandler) CreateBoardTemplate(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}

	var req CreateBoardTemplateRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}

	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	whoCanUse, err := parseUUIDList(req.WhoCanUse)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidWhoCanUse.Error())
		return
	}

	template, err := h.bc.CreateTemplateFromBoard(r.Context(), app.CreateBoardTemplateInput{
		BoardID:     boardID,
		ProjectID:   projectID,
		UserID:      userID,
		Name:        req.Name,
		Description: req.Description,
		Comment:     req.Comment,
		WhoCanUse:   whoCanUse,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusCreated, template)
}

// ListBoardTemplates godoc
// @Summary List board templates
// @Description Returns templates accessible to a user
// @Tags boards
// @Produce json
// @Success 200 {object} ListBoardTemplatesResponse
// @Failure 400 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/boards/templates [get]
func (h *ProjectHandler) ListBoardTemplates(w http.ResponseWriter, r *http.Request) {
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	templates, err := h.bc.ListTemplates(r.Context(), userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusOK, ListBoardTemplatesResponse{Templates: templates, Total: len(templates)})
}

// ListRecommendedBoardTemplates godoc
// @Summary List recommended board templates
// @Description Returns board templates ranked by similarity with the current board and project context
// @Tags boards
// @Produce json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param limit query int false "Limit"
// @Success 200 {object} ListRecommendedBoardTemplatesResponse
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/templates/recommended [get]
func (h *ProjectHandler) ListRecommendedBoardTemplates(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	limit := 0
	if raw := strings.TrimSpace(r.URL.Query().Get("limit")); raw != "" {
		limit, err = strconv.Atoi(raw)
		if err != nil {
			writeError(w, http.StatusBadRequest, domain.ErrInvalidInput.Error())
			return
		}
	}

	templates, err := h.bc.ListRecommendedTemplates(r.Context(), projectID, boardID, userID, limit)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusOK, ListRecommendedBoardTemplatesResponse{Templates: templates, Total: len(templates)})
}

// RecommendBoardTemplates godoc
// @Summary Recommend board templates for a draft board
// @Description Returns board templates ranked by similarity with the intended board and project context, without requiring an existing board
// @Tags boards
// @Accept json
// @Produce json
// @Param id path string true "Project ID"
// @Param request body RecommendBoardTemplatesRequest true "Draft board context"
// @Success 200 {object} ListRecommendedBoardTemplatesResponse
// @Failure 400 {object} errorResponse
// @Failure 401 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/templates/recommended [post]
func (h *ProjectHandler) RecommendBoardTemplates(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}

	var req RecommendBoardTemplatesRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}

	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	limit := 0
	if req.Limit != nil {
		limit = *req.Limit
	}

	templates, err := h.bc.ListRecommendedTemplatesFromDraft(r.Context(), app.RecommendBoardTemplatesInput{
		ProjectID:     projectID,
		UserID:        userID,
		Title:         req.Title,
		Comment:       req.Comment,
		Status:        req.Status,
		BoardStyle:    req.BoardStyle,
		PersonalStyle: req.PersonalStyle,
		BoardType:     req.BoardType,
		Limit:         limit,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusOK, ListRecommendedBoardTemplatesResponse{Templates: templates, Total: len(templates)})
}

// GetBoardTemplate godoc
// @Summary Get board template
// @Description Returns template details
// @Tags boards
// @Produce json
// @Param templateID path string true "Template ID"
// @Success 200 {object} domain.BoardTemplate
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/boards/templates/{templateID} [get]
func (h *ProjectHandler) GetBoardTemplate(w http.ResponseWriter, r *http.Request) {
	templateID, err := parseUUIDParam(chi.URLParam(r, "templateID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTemplateID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	template, err := h.bc.GetTemplate(r.Context(), templateID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusOK, template)
}

// DeleteBoardTemplate godoc
// @Summary Delete board template
// @Description Deletes template created by user
// @Tags boards
// @Param templateID path string true "Template ID"
// @Success 204 {string} string "No Content"
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/boards/templates/{templateID} [delete]
func (h *ProjectHandler) DeleteBoardTemplate(w http.ResponseWriter, r *http.Request) {
	templateID, err := parseUUIDParam(chi.URLParam(r, "templateID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTemplateID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	if err := requireDeleteAccess(r); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	if err := h.bc.DeleteTemplate(r.Context(), templateID, userID); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	w.WriteHeader(http.StatusNoContent)
}

// ListColumns godoc
// @Summary List columns
// @Description Returns columns for a board
// @Tags columns
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param group_key query string false "Group key"
// @Success 200 {object} ListColumnsResponse
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/columns [get]
func (h *ProjectHandler) ListColumns(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	var groupKey *string
	if raw := strings.TrimSpace(r.URL.Query().Get("group_key")); raw != "" {
		groupKey = &raw
	}

	columns, err := h.cc.ListColumns(r.Context(), boardID, projectID, userID, groupKey)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	applySafeModeColumns(columns, requestSafeMode(r))

	writeJSON(w, http.StatusOK, ListColumnsResponse{Columns: columns, Total: len(columns)})
}

// CreateColumn godoc
// @Summary Create column
// @Description Creates a column in a board, optionally from template
// @Tags columns
// @Accept  json
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param column body CreateColumnRequest true "Column request"
// @Success 201 {object} domain.Column
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/columns [post]
func (h *ProjectHandler) CreateColumn(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}

	var req CreateColumnRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}
	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	templateID, err := parseOptionalUUID(req.TemplateID)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTemplateIDParam.Error())
		return
	}

	var visibleRoles *[]string
	if req.VisibleForRoles != nil {
		visibleRoles = &req.VisibleForRoles
	}

	column, err := h.cc.CreateColumn(r.Context(), app.CreateColumnInput{
		ProjectID:       projectID,
		BoardID:         boardID,
		UserID:          userID,
		Title:           req.Title,
		Comment:         req.Comment,
		Color:           req.Color,
		Status:          req.Status,
		VisibleForRoles: visibleRoles,
		TemplateID:      templateID,
		GroupKey:        req.GroupKey,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	safeMode := requestSafeMode(r)
	h.enqueueColumnModeration(r.Context(), column.ID, column.Title, column.Comment, "create")
	if safeMode {
		column, err = h.waitForColumnModeration(r.Context(), projectID, boardID, column.ID, userID, column)
		if err != nil {
			writeError(w, http.StatusInternalServerError, moderationWaitHTTPMessage)
			return
		}
	}
	applySafeModeColumn(column, safeMode)

	h.emitEvent(projectID, boardID, column.ID, userID, "column.created", nil)
	writeJSON(w, http.StatusCreated, column)
}

// UpdateColumn godoc
// @Summary Update column
// @Description Updates a column
// @Tags columns
// @Accept  json
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param columnID path string true "Column ID"
// @Param column body UpdateColumnRequest true "Column update"
// @Success 200 {object} domain.Column
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/columns/{columnID} [put]
func (h *ProjectHandler) UpdateColumn(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	columnID, err := parseUUIDParam(chi.URLParam(r, "columnID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidColumnID.Error())
		return
	}

	var req UpdateColumnRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}
	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	var visibleRoles *[]string
	if req.VisibleForRoles != nil {
		visibleRoles = &req.VisibleForRoles
	}

	column, err := h.cc.UpdateColumn(r.Context(), app.UpdateColumnInput{
		ID:              columnID,
		ProjectID:       projectID,
		BoardID:         boardID,
		UserID:          userID,
		Title:           req.Title,
		Comment:         req.Comment,
		Color:           req.Color,
		Status:          req.Status,
		VisibleForRoles: visibleRoles,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	safeMode := requestSafeMode(r)
	if req.Title != nil || req.Comment != nil {
		h.enqueueColumnModeration(r.Context(), column.ID, column.Title, column.Comment, "update")
		if safeMode {
			column, err = h.waitForColumnModeration(r.Context(), projectID, boardID, column.ID, userID, column)
			if err != nil {
				writeError(w, http.StatusInternalServerError, moderationWaitHTTPMessage)
				return
			}
		}
	}
	applySafeModeColumn(column, safeMode)

	h.emitEvent(projectID, boardID, columnID, userID, "column.updated", nil)
	writeJSON(w, http.StatusOK, column)
}

// DeleteColumn godoc
// @Summary Delete column
// @Description Soft deletes a column
// @Tags columns
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param columnID path string true "Column ID"
// @Success 204 {string} string "No Content"
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/columns/{columnID} [delete]
func (h *ProjectHandler) DeleteColumn(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	columnID, err := parseUUIDParam(chi.URLParam(r, "columnID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidColumnID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	if err := requireDeleteAccess(r); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	if err := h.cc.DeleteColumn(r.Context(), columnID, boardID, projectID, userID); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	h.emitEvent(projectID, boardID, columnID, userID, "column.deleted", nil)
	w.WriteHeader(http.StatusNoContent)
}

// GetColumn godoc
// @Summary Get column
// @Description Returns a column by id
// @Tags columns
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param columnID path string true "Column ID"
// @Success 200 {object} domain.Column
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/columns/{columnID} [get]
func (h *ProjectHandler) GetColumn(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	columnID, err := parseUUIDParam(chi.URLParam(r, "columnID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidColumnID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	column, err := h.cc.GetColumn(r.Context(), columnID, boardID, projectID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	applySafeModeColumn(column, requestSafeMode(r))

	writeJSON(w, http.StatusOK, column)
}

// GetColumnEditContent godoc
// @Summary Get column edit content
// @Description Returns raw and safe-mode column content for edit forms
// @Tags columns
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param columnID path string true "Column ID"
// @Success 200 {object} EditableColumnResponse
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/columns/{columnID}/edit [get]
func (h *ProjectHandler) GetColumnEditContent(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	columnID, err := parseUUIDParam(chi.URLParam(r, "columnID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidColumnID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	column, err := h.cc.GetColumn(r.Context(), columnID, boardID, projectID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusOK, newEditableColumnResponse(column))
}

// ReorderColumns godoc
// @Summary Reorder columns
// @Description Updates ordering of columns in a board
// @Tags columns
// @Accept  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param reorder body ReorderColumnsRequest true "Column order"
// @Success 204 {string} string "No Content"
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/columns/reorder [put]
func (h *ProjectHandler) ReorderColumns(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}

	var req ReorderColumnsRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}
	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	if len(req.ColumnIDs) == 0 {
		writeError(w, http.StatusBadRequest, domain.ErrColumnIDsRequired.Error())
		return
	}

	orderedIDs, err := parseUUIDList(req.ColumnIDs)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidColumnID.Error())
		return
	}

	if err := h.cc.ReorderColumns(r.Context(), app.ReorderColumnsInput{
		ProjectID: projectID,
		BoardID:   boardID,
		UserID:    userID,
		GroupKey:  req.GroupKey,
		ColumnIDs: orderedIDs,
	}); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	h.emitEvent(projectID, boardID, uuid.Nil, userID, "column.reordered", map[string]interface{}{
		"column_ids": req.ColumnIDs,
		"group_key":  req.GroupKey,
	})
	w.WriteHeader(http.StatusNoContent)
}

// DuplicateColumn godoc
// @Summary Duplicate column
// @Description Duplicates a column within a board
// @Tags columns
// @Accept  json
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param columnID path string true "Column ID"
// @Param column body DuplicateColumnRequest true "Duplicate column request"
// @Success 201 {object} domain.Column
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/columns/{columnID}/duplicate [post]
func (h *ProjectHandler) DuplicateColumn(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	columnID, err := parseUUIDParam(chi.URLParam(r, "columnID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidColumnID.Error())
		return
	}

	var req DuplicateColumnRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}
	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	column, err := h.cc.DuplicateColumn(r.Context(), app.DuplicateColumnInput{
		ProjectID: projectID,
		BoardID:   boardID,
		UserID:    userID,
		ColumnID:  columnID,
		Title:     req.Title,
		GroupKey:  req.GroupKey,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	safeMode := requestSafeMode(r)
	h.enqueueColumnModeration(r.Context(), column.ID, column.Title, column.Comment, "duplicate")
	if safeMode {
		column, err = h.waitForColumnModeration(r.Context(), projectID, boardID, column.ID, userID, column)
		if err != nil {
			writeError(w, http.StatusInternalServerError, moderationWaitHTTPMessage)
			return
		}
	}
	applySafeModeColumn(column, safeMode)

	h.emitEvent(projectID, boardID, column.ID, userID, "column.duplicated", map[string]interface{}{
		"source_column_id": columnID.String(),
	})
	writeJSON(w, http.StatusCreated, column)
}

// CreateColumnTemplate godoc
// @Summary Create column template
// @Description Creates a template from a column
// @Tags columns
// @Accept  json
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param columnID path string true "Column ID"
// @Param template body CreateColumnTemplateRequest true "Template request"
// @Success 201 {object} domain.ColumnTemplate
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/columns/{columnID}/templates [post]
func (h *ProjectHandler) CreateColumnTemplate(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	columnID, err := parseUUIDParam(chi.URLParam(r, "columnID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidColumnID.Error())
		return
	}

	var req CreateColumnTemplateRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}
	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	whoCanUse, err := parseUUIDList(req.WhoCanUse)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidWhoCanUse.Error())
		return
	}

	template, err := h.cc.CreateTemplateFromColumn(r.Context(), app.CreateColumnTemplateInput{
		ColumnID:    columnID,
		BoardID:     boardID,
		ProjectID:   projectID,
		UserID:      userID,
		Name:        req.Name,
		Description: req.Description,
		Comment:     req.Comment,
		WhoCanUse:   whoCanUse,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusCreated, template)
}

// ListColumnTemplates godoc
// @Summary List column templates
// @Description Returns column templates accessible to a user
// @Tags columns
// @Produce json
// @Success 200 {object} ListColumnTemplatesResponse
// @Failure 400 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/boards/columns/templates [get]
func (h *ProjectHandler) ListColumnTemplates(w http.ResponseWriter, r *http.Request) {
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	templates, err := h.cc.ListTemplates(r.Context(), userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusOK, ListColumnTemplatesResponse{Templates: templates, Total: len(templates)})
}

// ListRecommendedColumnTemplates godoc
// @Summary List recommended column templates
// @Description Returns column templates ranked by similarity with the current column, board and project context
// @Tags columns
// @Produce json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param columnID path string true "Column ID"
// @Param limit query int false "Limit"
// @Success 200 {object} ListRecommendedColumnTemplatesResponse
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/columns/{columnID}/templates/recommended [get]
func (h *ProjectHandler) ListRecommendedColumnTemplates(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	columnID, err := parseUUIDParam(chi.URLParam(r, "columnID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidColumnID.Error())
		return
	}
	userID, err := parseUserIDRequest(r, "")
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	limit := 0
	if raw := strings.TrimSpace(r.URL.Query().Get("limit")); raw != "" {
		limit, err = strconv.Atoi(raw)
		if err != nil {
			writeError(w, http.StatusBadRequest, domain.ErrInvalidInput.Error())
			return
		}
	}

	templates, err := h.cc.ListRecommendedTemplates(r.Context(), projectID, boardID, columnID, userID, limit)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusOK, ListRecommendedColumnTemplatesResponse{Templates: templates, Total: len(templates)})
}

// RecommendColumnTemplates godoc
// @Summary Recommend column templates for a draft column
// @Description Returns column templates ranked by similarity with the intended column, board and project context, without requiring an existing column
// @Tags columns
// @Accept json
// @Produce json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param request body RecommendColumnTemplatesRequest true "Draft column context"
// @Success 200 {object} ListRecommendedColumnTemplatesResponse
// @Failure 400 {object} errorResponse
// @Failure 401 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/columns/templates/recommended [post]
func (h *ProjectHandler) RecommendColumnTemplates(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}

	var req RecommendColumnTemplatesRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}

	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	limit := 0
	if req.Limit != nil {
		limit = *req.Limit
	}

	templates, err := h.cc.ListRecommendedTemplatesFromDraft(r.Context(), app.RecommendColumnTemplatesInput{
		ProjectID:       projectID,
		BoardID:         boardID,
		UserID:          userID,
		Title:           req.Title,
		Comment:         req.Comment,
		Color:           req.Color,
		Status:          req.Status,
		VisibleForRoles: req.VisibleForRoles,
		Limit:           limit,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusOK, ListRecommendedColumnTemplatesResponse{Templates: templates, Total: len(templates)})
}

// GetColumnTemplate godoc
// @Summary Get column template
// @Description Returns column template details
// @Tags columns
// @Produce json
// @Param templateID path string true "Template ID"
// @Success 200 {object} domain.ColumnTemplate
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/boards/columns/templates/{templateID} [get]
func (h *ProjectHandler) GetColumnTemplate(w http.ResponseWriter, r *http.Request) {
	templateID, err := parseUUIDParam(chi.URLParam(r, "templateID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTemplateID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	template, err := h.cc.GetTemplate(r.Context(), templateID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusOK, template)
}

// DeleteColumnTemplate godoc
// @Summary Delete column template
// @Description Deletes column template created by user
// @Tags columns
// @Param templateID path string true "Template ID"
// @Success 204 {string} string "No Content"
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/boards/columns/templates/{templateID} [delete]
func (h *ProjectHandler) DeleteColumnTemplate(w http.ResponseWriter, r *http.Request) {
	templateID, err := parseUUIDParam(chi.URLParam(r, "templateID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTemplateID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	if err := requireDeleteAccess(r); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	if err := h.cc.DeleteTemplate(r.Context(), templateID, userID); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	w.WriteHeader(http.StatusNoContent)
}

// SearchTasks godoc
// @Summary Search tasks
// @Description Returns tasks for a board with filters and fuzzy search; deep mode skips inaccessible nested projects instead of failing the whole request
// @Tags tasks
// @Accept  json
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param search body SearchTasksRequest true "Search filters"
// @Success 200 {object} ListTasksResponse
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/tasks/search [post]
func (h *ProjectHandler) SearchTasks(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}

	var req SearchTasksRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}
	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	var columnID *uuid.UUID
	if req.ColumnID != nil {
		parsed, err := parseOptionalUUID(req.ColumnID)
		if err != nil {
			writeError(w, http.StatusBadRequest, domain.ErrInvalidColumnIDParam.Error())
			return
		}
		columnID = parsed
	}

	columnIDs, err := parseUUIDList(req.ColumnIDs)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidColumnIDs.Error())
		return
	}

	var assigneeID *uuid.UUID
	if req.AssigneeID != nil && strings.TrimSpace(*req.AssigneeID) != "" {
		parsed, err := uuid.Parse(*req.AssigneeID)
		if err != nil {
			writeError(w, http.StatusBadRequest, domain.ErrInvalidAssigneeID.Error())
			return
		}
		assigneeID = &parsed
	}

	var reviewerID *uuid.UUID
	if req.ReviewerID != nil && strings.TrimSpace(*req.ReviewerID) != "" {
		parsed, err := uuid.Parse(*req.ReviewerID)
		if err != nil {
			writeError(w, http.StatusBadRequest, domain.ErrInvalidReviewerID.Error())
			return
		}
		reviewerID = &parsed
	}
	mode := ""
	if req.Mode != nil {
		mode = *req.Mode
	}

	tasks, total, err := h.tc.SearchTasks(r.Context(), app.SearchTasksInput{
		ProjectID:  projectID,
		BoardID:    boardID,
		UserID:     userID,
		Query:      req.Query,
		ColumnID:   columnID,
		ColumnIDs:  columnIDs,
		Priority:   req.Priority,
		SprintID:   req.SprintID,
		AssigneeID: assigneeID,
		ReviewerID: reviewerID,
		Favorite:   req.Favorite,
		Done:       req.Done,
		Limit:      req.Limit,
		Offset:     req.Offset,
		Mode:       mode,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	h.applySafeModeTasksForViewer(tasks, requestSafeMode(r), userID)

	writeJSON(w, http.StatusOK, ListTasksResponse{Tasks: tasks, Total: total})
}

// CreateTask godoc
// @Summary Create task
// @Description Creates a task in a board/column
// @Tags tasks
// @Accept  json
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param task body CreateTaskRequest true "Task request"
// @Success 201 {object} domain.Task
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/tasks [post]
func (h *ProjectHandler) CreateTask(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}

	var req CreateTaskRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}
	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	columnID, err := uuid.Parse(req.ColumnID)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidColumnIDParam.Error())
		return
	}
	subProjectID, err := parseOptionalUUID(req.SubProjectID)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidSubProjectID.Error())
		return
	}
	startDate, err := parseOptionalTime(req.StartDate)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidStartDate.Error())
		return
	}
	endDate, err := parseOptionalTime(req.EndDate)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidEndDate.Error())
		return
	}

	parentIDs, err := parseUUIDList(req.ParentTaskIDs)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidParentTaskIDs.Error())
		return
	}

	task, err := h.tc.CreateTask(r.Context(), app.CreateTaskInput{
		ProjectID:       projectID,
		BoardID:         boardID,
		ColumnID:        columnID,
		UserID:          userID,
		SubProjectID:    subProjectID,
		StartDate:       startDate,
		EndDate:         endDate,
		Title:           req.Title,
		Description:     req.Description,
		Comment:         req.Comment,
		Priority:        req.Priority,
		Sprint:          req.Sprint,
		Difficulty:      req.Difficulty,
		ColorIndication: req.ColorIndication,
		VisibleForRoles: req.VisibleForRoles,
		ParentTaskIDs:   parentIDs,
		Status:          req.Status,
		Style:           req.Style,
		Assignees:       req.Assignees,
		AssigneesImg:    req.AssigneesImg,
		Reviewers:       req.Reviewers,
		Links:           req.Links,
		Favorite:        req.Favorite,
		Done:            req.Done,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	safeMode := requestSafeMode(r)
	h.enqueueTaskModeration(r.Context(), task.ID, task.Title, task.Description, task.Comment, "create")
	if safeMode {
		task, err = h.waitForTaskModeration(r.Context(), projectID, boardID, task.ID, userID, task)
		if err != nil {
			writeError(w, http.StatusInternalServerError, moderationWaitHTTPMessage)
			return
		}
	}
	applySafeModeTask(task, safeMode)

	h.emitEvent(projectID, boardID, task.ID, userID, "task.created", nil)
	writeJSON(w, http.StatusCreated, task)
}

// UpdateTask godoc
// @Summary Update task
// @Description Updates a task
// @Tags tasks
// @Accept  json
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param taskID path string true "Task ID"
// @Param task body UpdateTaskRequest true "Task update"
// @Success 200 {object} domain.Task
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/tasks/{taskID} [put]
func (h *ProjectHandler) UpdateTask(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	taskID, err := parseUUIDParam(chi.URLParam(r, "taskID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTaskID.Error())
		return
	}

	var req UpdateTaskRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}
	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	safeMode := requestSafeMode(r)
	var currentTask *domain.Task
	if safeMode && (req.Title != nil || req.Description != nil || req.Comment != nil) {
		current, getErr := h.tc.GetTask(r.Context(), taskID, boardID, projectID, userID)
		if getErr != nil {
			slog.WarnContext(
				r.Context(),
				"UpdateTask safe-mode preload failed",
				"project_id", projectID,
				"board_id", boardID,
				"task_id", taskID,
				"user_id", userID,
				"error", getErr,
			)
		} else {
			currentTask = current
			if shouldIgnoreSafeModeTaskTitleUpdate(current, req.Title) {
				req.Title = nil
			}
			if shouldIgnoreSafeModeTaskDescriptionUpdate(current, req.Description) {
				req.Description = nil
			}
			if shouldIgnoreSafeModeTaskCommentUpdate(current, req.Comment) {
				req.Comment = nil
			}
		}
	}

	parentIDs, err := parseUUIDList(req.ParentTaskIDs)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidParentTaskIDs.Error())
		return
	}
	subProjectID, subProjectSet, err := parseNullableUUIDPtr(req.SubProjectID)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidSubProjectID.Error())
		return
	}
	startDate, startDateSet, err := parseNullableTimePtr(req.StartDate)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidStartDate.Error())
		return
	}
	endDate, endDateSet, err := parseNullableTimePtr(req.EndDate)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidEndDate.Error())
		return
	}
	if currentTask != nil && isTaskUpdateRequestEmpty(req, subProjectSet, startDateSet, endDateSet) {
		h.allowRawTaskForViewer(userID, taskID)
		h.applySafeModeTaskForViewer(currentTask, safeMode, userID)
		writeJSON(w, http.StatusOK, currentTask)
		return
	}

	var visibleRoles *[]string
	if req.VisibleForRoles != nil {
		visibleRoles = &req.VisibleForRoles
	}
	var assignees *[]string
	if req.Assignees != nil {
		assignees = &req.Assignees
	}
	var assigneesImg *[]string
	if req.AssigneesImg != nil {
		assigneesImg = &req.AssigneesImg
	}
	var reviewers *[]string
	if req.Reviewers != nil {
		reviewers = &req.Reviewers
	}
	var links *[]string
	if req.Links != nil {
		links = &req.Links
	}
	var parentTaskIDs *[]uuid.UUID
	if req.ParentTaskIDs != nil {
		parentTaskIDs = &parentIDs
	}

	task, err := h.tc.UpdateTask(r.Context(), app.UpdateTaskInput{
		ID:              taskID,
		ProjectID:       projectID,
		BoardID:         boardID,
		UserID:          userID,
		SubProjectID:    subProjectID,
		SubProjectSet:   subProjectSet,
		StartDate:       startDate,
		EndDate:         endDate,
		StartDateSet:    startDateSet,
		EndDateSet:      endDateSet,
		Title:           req.Title,
		Description:     req.Description,
		Comment:         req.Comment,
		Priority:        req.Priority,
		Sprint:          req.Sprint,
		Difficulty:      req.Difficulty,
		ColorIndication: req.ColorIndication,
		VisibleForRoles: visibleRoles,
		ParentTaskIDs:   parentTaskIDs,
		Status:          req.Status,
		Style:           req.Style,
		Assignees:       assignees,
		AssigneesImg:    assigneesImg,
		Reviewers:       reviewers,
		Links:           links,
		Favorite:        req.Favorite,
		Done:            req.Done,
	})
	if err != nil {
		status, message := mapError(err)
		if status >= http.StatusInternalServerError {
			slog.ErrorContext(
				r.Context(),
				"UpdateTask failed",
				"project_id", projectID,
				"board_id", boardID,
				"task_id", taskID,
				"user_id", userID,
				"error", err,
			)
		}
		writeError(w, status, message)
		return
	}
	if req.Title != nil || req.Description != nil || req.Comment != nil {
		h.enqueueTaskModeration(r.Context(), task.ID, task.Title, task.Description, task.Comment, "update")
		if safeMode {
			task, err = h.waitForTaskModeration(r.Context(), projectID, boardID, task.ID, userID, task)
			if err != nil {
				slog.WarnContext(
					r.Context(),
					"UpdateTask moderation wait failed",
					"project_id", projectID,
					"board_id", boardID,
					"task_id", taskID,
					"user_id", userID,
					"error", err,
				)
			}
		}
	}
	if safeMode && currentTask != nil {
		h.allowRawTaskForViewer(userID, task.ID)
	}
	h.applySafeModeTaskForViewer(task, safeMode, userID)

	h.emitEvent(projectID, boardID, taskID, userID, "task.updated", nil)
	writeJSON(w, http.StatusOK, task)
}

// DeleteTask godoc
// @Summary Delete task
// @Description Soft deletes a task
// @Tags tasks
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param taskID path string true "Task ID"
// @Success 204 {string} string "No Content"
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/tasks/{taskID} [delete]
func (h *ProjectHandler) DeleteTask(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	taskID, err := parseUUIDParam(chi.URLParam(r, "taskID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTaskID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	if err := requireDeleteAccess(r); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	if err := h.tc.DeleteTask(r.Context(), taskID, boardID, projectID, userID); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	h.emitEvent(projectID, boardID, taskID, userID, "task.deleted", nil)
	w.WriteHeader(http.StatusNoContent)
}

// GetTask godoc
// @Summary Get task
// @Description Returns detailed task information
// @Tags tasks
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param taskID path string true "Task ID"
// @Success 200 {object} domain.Task
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/tasks/{taskID} [get]
func (h *ProjectHandler) GetTask(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	taskID, err := parseUUIDParam(chi.URLParam(r, "taskID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTaskID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	task, err := h.tc.GetTask(r.Context(), taskID, boardID, projectID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	safeMode := requestSafeMode(r)
	if safeMode {
		task, err = h.waitForTaskModeration(r.Context(), projectID, boardID, taskID, userID, task)
		if err != nil {
			status, message := mapError(err)
			writeError(w, status, message)
			return
		}
	}
	h.applySafeModeTaskForViewer(task, safeMode, userID)

	writeJSON(w, http.StatusOK, task)
}

// GetTaskEditContent godoc
// @Summary Get task edit content
// @Description Returns raw and safe-mode task content for edit forms
// @Tags tasks
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param taskID path string true "Task ID"
// @Success 200 {object} EditableTaskResponse
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/tasks/{taskID}/edit [get]
func (h *ProjectHandler) GetTaskEditContent(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	taskID, err := parseUUIDParam(chi.URLParam(r, "taskID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTaskID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	task, err := h.tc.GetTask(r.Context(), taskID, boardID, projectID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusOK, newEditableTaskResponse(task))
}

// GetTaskAnalysis godoc
// @Summary Get task Kano/MoSCoW analysis
// @Description Returns analysis for a task and optional related task scope
// @Tags tasks
// @Produce json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param taskID path string true "Task ID"
// @Param include_subtasks query bool false "Include recursive subtasks from parent_task_ids"
// @Param task_ids query string false "Additional task IDs (comma separated or repeated)"
// @Success 200 {object} domain.TaskAnalysisReport
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/tasks/{taskID}/analysis [get]
func (h *ProjectHandler) GetTaskAnalysis(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	taskID, err := parseUUIDParam(chi.URLParam(r, "taskID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTaskID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	includeSubtasks, err := parseBoolQueryParam(r, "include_subtasks")
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidInput.Error())
		return
	}
	taskIDs, err := parseUUIDListQueryParam(r.URL.Query()["task_ids"])
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTaskID.Error())
		return
	}

	report, err := h.tc.GetTaskAnalysis(r.Context(), app.GetTaskAnalysisInput{
		ProjectID:       projectID,
		BoardID:         boardID,
		TaskID:          taskID,
		UserID:          userID,
		TaskIDs:         taskIDs,
		IncludeSubtasks: includeSubtasks,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusOK, report)
}

// UpsertTaskAnalysis godoc
// @Summary Save task Kano/MoSCoW analysis
// @Description Saves analysis for current task and optional related scope
// @Tags tasks
// @Accept json
// @Produce json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param taskID path string true "Task ID"
// @Param payload body UpsertTaskAnalysisRequest true "Analysis payload"
// @Success 200 {object} domain.TaskAnalysisReport
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/tasks/{taskID}/analysis [put]
func (h *ProjectHandler) UpsertTaskAnalysis(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	taskID, err := parseUUIDParam(chi.URLParam(r, "taskID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTaskID.Error())
		return
	}

	var req UpsertTaskAnalysisRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}
	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	taskIDs, err := parseUUIDList(req.TaskIDs)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTaskID.Error())
		return
	}

	var kano *app.TaskAnalysisAspectInput
	if req.Kano != nil {
		kano = &app.TaskAnalysisAspectInput{
			Status:  strings.TrimSpace(req.Kano.Status),
			Rating:  req.Kano.Rating,
			Comment: req.Kano.Comment,
		}
	}

	var moscow *app.TaskAnalysisAspectInput
	if req.Moscow != nil {
		moscow = &app.TaskAnalysisAspectInput{
			Status:  strings.TrimSpace(req.Moscow.Status),
			Rating:  req.Moscow.Rating,
			Comment: req.Moscow.Comment,
		}
	}

	report, err := h.tc.UpsertTaskAnalysis(r.Context(), app.UpsertTaskAnalysisInput{
		ProjectID:       projectID,
		BoardID:         boardID,
		TaskID:          taskID,
		UserID:          userID,
		TaskIDs:         taskIDs,
		IncludeSubtasks: req.IncludeSubtasks,
		Kano:            kano,
		Moscow:          moscow,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusOK, report)
}

// MoveTask godoc
// @Summary Move task
// @Description Moves a task between columns or reorders within a column
// @Tags tasks
// @Accept  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param taskID path string true "Task ID"
// @Param move body MoveTaskRequest true "Move task request"
// @Success 204 {string} string "No Content"
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/tasks/{taskID}/move [post]
func (h *ProjectHandler) MoveTask(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	taskID, err := parseUUIDParam(chi.URLParam(r, "taskID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTaskID.Error())
		return
	}

	var req MoveTaskRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}
	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	toColumnID, err := uuid.Parse(req.ToColumnID)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidToColumnID.Error())
		return
	}
	orderedIDs, err := parseUUIDList(req.OrderedIDs)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidOrderedIDs.Error())
		return
	}

	if err := h.tc.MoveTask(r.Context(), app.MoveTaskInput{
		ProjectID:  projectID,
		BoardID:    boardID,
		TaskID:     taskID,
		UserID:     userID,
		ToColumnID: toColumnID,
		OrderedIDs: orderedIDs,
		Position:   req.Position,
	}); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	h.emitEvent(projectID, boardID, taskID, userID, "task.moved", taskMovedEventData(req))
	h.emitEvent(projectID, boardID, taskID, userID, "task.updated", nil)
	w.WriteHeader(http.StatusNoContent)
}

// CreateTaskSubProject godoc
// @Summary Create subproject for task
// @Description Creates a new project and links it to a task as a subproject
// @Tags tasks
// @Accept  json
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param taskID path string true "Task ID"
// @Param subproject body CreateTaskSubProjectRequest true "Subproject request"
// @Success 201 {object} domain.Project
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 409 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/tasks/{taskID}/subproject [post]
func (h *ProjectHandler) CreateTaskSubProject(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	taskID, err := parseUUIDParam(chi.URLParam(r, "taskID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTaskID.Error())
		return
	}

	var req CreateTaskSubProjectRequest
	if err := decodeJSON(w, r, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}
	userID, err := parseUserIDRequest(r, req.UserID)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	task, err := h.tc.GetTask(r.Context(), taskID, boardID, projectID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	if task.SubProjectID != nil {
		writeError(w, http.StatusConflict, domain.ErrSubProjectAlreadySet.Error())
		return
	}

	title := task.Title
	if req.Title != nil && strings.TrimSpace(*req.Title) != "" {
		title = *req.Title
	}

	created, err := h.uc.CreateProject(r.Context(), app.CreateProjectInput{
		UserID:          userID,
		Title:           title,
		Comment:         req.Comment,
		BoardStyle:      req.BoardStyle,
		VisibleForRoles: req.VisibleForRoles,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	safeMode := requestSafeMode(r)
	h.enqueueProjectModeration(r.Context(), created.ID, created.Title, created.Comment, "create")
	if safeMode {
		created, err = h.waitForProjectModeration(r.Context(), created.ID, userID, created)
		if err != nil {
			writeError(w, http.StatusInternalServerError, moderationWaitHTTPMessage)
			return
		}
	}
	applySafeModeProject(created, safeMode)

	if _, err := h.tc.UpdateTask(r.Context(), app.UpdateTaskInput{
		ID:            taskID,
		ProjectID:     projectID,
		BoardID:       boardID,
		UserID:        userID,
		SubProjectID:  &created.ID,
		SubProjectSet: true,
	}); err != nil {
		_ = h.uc.DeleteProject(r.Context(), created.ID, userID)
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	h.emitEvent(projectID, boardID, taskID, userID, "task.subproject.created", map[string]interface{}{
		"subproject_id": created.ID.String(),
	})
	writeJSON(w, http.StatusCreated, created)
}

// ListTaskFiles godoc
// @Summary List task files
// @Description Returns metadata for files attached to a task
// @Tags tasks
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param taskID path string true "Task ID"
// @Success 200 {array} domain.TaskFile
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/tasks/{taskID}/files [get]
func (h *ProjectHandler) ListTaskFiles(w http.ResponseWriter, r *http.Request) {
	_, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	_, err = parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	taskID, err := parseUUIDParam(chi.URLParam(r, "taskID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTaskID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	files, err := h.tc.ListTaskFiles(r.Context(), taskID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	if requestSafeMode(r) {
		files, err = h.waitForTaskFilesModeration(r.Context(), taskID, userID, files)
		if err != nil {
			status, message := mapError(err)
			writeError(w, status, message)
			return
		}
	}

	writeJSON(w, http.StatusOK, files)
}

// UploadTaskFile godoc
// @Summary Upload task file
// @Description Uploads a file for a task
// @Tags tasks
// @Accept multipart/form-data
// @Produce  json
// @Param id path string true "Project ID"
// @Param boardID path string true "Board ID"
// @Param taskID path string true "Task ID"
// @Param file formData file true "File"
// @Success 200 {object} domain.TaskFile
// @Failure 400 {object} errorResponse
// @Failure 403 {object} errorResponse
// @Failure 409 {object} errorResponse
// @Failure 413 {object} errorResponse
// @Failure 415 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/boards/{boardID}/tasks/{taskID}/files [post]
func (h *ProjectHandler) UploadTaskFile(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	boardID, err := parseUUIDParam(chi.URLParam(r, "boardID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidBoardID.Error())
		return
	}
	taskID, err := parseUUIDParam(chi.URLParam(r, "taskID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTaskID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	r.Body = http.MaxBytesReader(w, r.Body, app.MaxUploadRequestBytes)
	reader, err := r.MultipartReader()
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidMultipartData.Error())
		return
	}

	var tempPath string
	var fileName string
	var sniff []byte
	var size int64

	for {
		part, err := reader.NextPart()
		if err == io.EOF {
			break
		}
		if err != nil {
			writeError(w, http.StatusBadRequest, domain.ErrInvalidMultipartData.Error())
			return
		}
		if part.FileName() == "" {
			part.Close()
			continue
		}
		if tempPath != "" {
			part.Close()
			writeError(w, http.StatusBadRequest, domain.ErrMultipleFilesNotSupported.Error())
			return
		}

		fileName = part.FileName()
		tempFile, err := os.CreateTemp("", "task-upload-*")
		if err != nil {
			writeError(w, http.StatusInternalServerError, domain.ErrInternal.Error())
			return
		}

		buf := make([]byte, 512)
		readBytes, readErr := io.ReadFull(part, buf)
		if readErr != nil && readErr != io.ErrUnexpectedEOF && readErr != io.EOF {
			_ = tempFile.Close()
			_ = os.Remove(tempFile.Name())
			part.Close()
			writeError(w, http.StatusBadRequest, domain.ErrInvalidFileData.Error())
			return
		}
		sniff = buf[:readBytes]

		multiReader := io.MultiReader(bytes.NewReader(sniff), part)
		written, err := copyWithLimit(tempFile, multiReader, app.MaxFileSizeBytes)
		part.Close()
		if err != nil {
			_ = tempFile.Close()
			_ = os.Remove(tempFile.Name())
			status, message := mapError(err)
			writeError(w, status, message)
			return
		}
		if err := tempFile.Close(); err != nil {
			_ = os.Remove(tempFile.Name())
			writeError(w, http.StatusInternalServerError, domain.ErrInternal.Error())
			return
		}

		tempPath = tempFile.Name()
		size = written
	}

	if tempPath == "" {
		writeError(w, http.StatusBadRequest, domain.ErrFileRequired.Error())
		return
	}
	defer os.Remove(tempPath)

	file, err := h.tc.UploadTaskFile(r.Context(), app.TaskFileUploadInput{
		TaskID:    taskID,
		ProjectID: projectID,
		BoardID:   boardID,
		UserID:    userID,
		TempPath:  tempPath,
		FileName:  fileName,
		Size:      size,
		Sniff:     sniff,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	if file.ModerationPending && file.ModerationHash != nil {
		h.enqueueTaskFileModeration(r.Context(), file.ID, file.ModerationHash, "upload")
		if requestSafeMode(r) {
			file, err = h.waitForTaskFileModeration(r.Context(), taskID, userID, file)
			if err != nil {
				status, message := mapError(err)
				writeError(w, status, message)
				return
			}
		}
	}

	writeJSON(w, http.StatusOK, file)
}

// DownloadTaskFile godoc
// @Summary Download task file
// @Description Streams a task file
// @Tags tasks
// @Produce application/octet-stream
// @Param fileID path string true "File ID"
// @Success 200 {file} file
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/boards/tasks/files/{fileID} [get]
func (h *ProjectHandler) DownloadTaskFile(w http.ResponseWriter, r *http.Request) {
	fileID, err := parseUUIDParam(chi.URLParam(r, "fileID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidFileID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}

	file, reader, err := h.tc.OpenTaskFile(r.Context(), fileID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	defer reader.Close()

	filename := downloadTaskFileName(file)
	w.Header().Set("Content-Type", file.FileType)
	w.Header().Set("Content-Disposition", fmt.Sprintf("attachment; filename=\"%s\"", filename))
	_, _ = io.Copy(w, reader)
}

// DeleteTaskFile godoc
// @Summary Delete task file
// @Description Deletes a task file
// @Tags tasks
// @Param fileID path string true "File ID"
// @Success 204 {string} string "No Content"
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/boards/tasks/files/{fileID} [delete]
func (h *ProjectHandler) DeleteTaskFile(w http.ResponseWriter, r *http.Request) {
	fileID, err := parseUUIDParam(chi.URLParam(r, "fileID"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidFileID.Error())
		return
	}
	userID, err := parseUserIDQuery(r)
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	if err := requireDeleteAccess(r); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	if err := h.tc.DeleteTaskFile(r.Context(), fileID, userID); err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	w.WriteHeader(http.StatusNoContent)
}

func decodeJSON(w http.ResponseWriter, r *http.Request, dst any) error {
	r.Body = http.MaxBytesReader(w, r.Body, maxRequestBodyBytes)
	dec := json.NewDecoder(r.Body)
	dec.DisallowUnknownFields()
	if err := dec.Decode(dst); err != nil {
		return err
	}
	if err := dec.Decode(&struct{}{}); err != io.EOF {
		return domain.ErrInvalidJSON
	}
	return nil
}

func writeJSON(w http.ResponseWriter, status int, payload any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(payload)
}

func writeError(w http.ResponseWriter, status int, message string) {
	writeJSON(w, status, errorResponse{Error: message})
}

func mapError(err error) (int, string) {
	switch {
	case errors.Is(err, domain.ErrInvalidInput):
		return http.StatusBadRequest, domain.ErrInvalidInput.Error()
	case errors.Is(err, domain.ErrInvalidChatID):
		return http.StatusBadRequest, domain.ErrInvalidChatID.Error()
	case errors.Is(err, domain.ErrInvalidChatType):
		return http.StatusBadRequest, domain.ErrInvalidChatType.Error()
	case errors.Is(err, domain.ErrAlreadyExists):
		return http.StatusConflict, domain.ErrAlreadyExists.Error()
	case errors.Is(err, domain.ErrLimitExceeded):
		return http.StatusConflict, domain.ErrLimitExceeded.Error()
	case errors.Is(err, domain.ErrDWHProfileRequired):
		return http.StatusConflict, domain.ErrDWHProfileRequired.Error()
	case errors.Is(err, domain.ErrDWHBootstrapNotAllowed):
		return http.StatusConflict, domain.ErrDWHBootstrapNotAllowed.Error()
	case errors.Is(err, domain.ErrNotFound):
		return http.StatusNotFound, domain.ErrNotFound.Error()
	case errors.Is(err, domain.ErrDeleteAccessRequired):
		return http.StatusForbidden, domain.ErrDeleteAccessRequired.Error()
	case errors.Is(err, domain.ErrForbidden):
		return http.StatusForbidden, domain.ErrForbidden.Error()
	case errors.Is(err, domain.ErrUnauthorized):
		return http.StatusUnauthorized, domain.ErrUnauthorized.Error()
	case errors.Is(err, domain.ErrUnsupported):
		return http.StatusUnsupportedMediaType, domain.ErrUnsupported.Error()
	case errors.Is(err, domain.ErrTooLarge):
		return http.StatusRequestEntityTooLarge, domain.ErrTooLarge.Error()
	default:
		return http.StatusInternalServerError, domain.ErrInternal.Error()
	}
}

func requireDeleteAccess(r *http.Request) error {
	impersonation, ok := requestImpersonationFromContext(r.Context())
	if !ok || !impersonation.Active {
		return nil
	}
	if !impersonation.DeleteAllowed {
		return domain.ErrDeleteAccessRequired
	}
	if !impersonation.DeleteAccessExpiresAt.IsZero() && time.Now().UTC().After(impersonation.DeleteAccessExpiresAt) {
		return domain.ErrDeleteAccessRequired
	}
	return nil
}

func parseUUIDParam(raw string) (uuid.UUID, error) {
	return uuid.Parse(raw)
}

func parseUserIDQuery(r *http.Request) (uuid.UUID, error) {
	if r != nil && strings.TrimSpace(r.URL.Query().Get("user_id")) != "" {
		return uuid.Nil, domain.ErrInvalidUserID
	}
	return parseUserIDRequest(r, "")
}

func parseUserIDRequest(r *http.Request, fallback string) (uuid.UUID, error) {
	if strings.TrimSpace(fallback) != "" {
		return uuid.Nil, domain.ErrInvalidUserID
	}
	if r == nil {
		return uuid.Nil, domain.ErrUnauthorized
	}
	if id, ok := requestUserIDFromContext(r.Context()); ok {
		return id, nil
	}
	return uuid.Nil, domain.ErrUnauthorized
}

func writeUserIDError(w http.ResponseWriter, err error) {
	if errors.Is(err, domain.ErrUnauthorized) {
		writeError(w, http.StatusUnauthorized, domain.ErrUnauthorized.Error())
		return
	}
	writeError(w, http.StatusBadRequest, domain.ErrInvalidUserID.Error())
}

func parseOptionalUUID(raw *string) (*uuid.UUID, error) {
	if raw == nil {
		return nil, nil
	}
	trimmed := strings.TrimSpace(*raw)
	if trimmed == "" {
		return nil, nil
	}
	parsed, err := uuid.Parse(trimmed)
	if err != nil {
		return nil, err
	}
	return &parsed, nil
}

func parseOptionalTime(raw *string) (*time.Time, error) {
	if raw == nil {
		return nil, nil
	}
	trimmed := strings.TrimSpace(*raw)
	if trimmed == "" {
		return nil, nil
	}
	parsed, err := time.Parse(time.RFC3339, trimmed)
	if err != nil {
		return nil, err
	}
	return &parsed, nil
}

func requestSafeMode(r *http.Request) bool {
	if r == nil {
		return false
	}
	value, ok := requestSafeModeFromContext(r.Context())
	return ok && value
}

func applySafeModeProjects(projects []*domain.Project, safeMode bool) {
	if !safeMode {
		return
	}
	for _, project := range projects {
		applySafeModeProject(project, safeMode)
	}
}

func applySafeModeProject(project *domain.Project, safeMode bool) {
	if project == nil || !safeMode {
		return
	}
	if project.TitleModerated != nil {
		project.Title = *project.TitleModerated
	}
	if project.CommentModerated != nil {
		project.Comment = project.CommentModerated
	}
}

func newEditableProjectResponse(project *domain.Project) EditableProjectResponse {
	raw := cloneProject(project)
	safeMode := cloneProject(project)
	applySafeModeProject(safeMode, true)
	return EditableProjectResponse{
		Raw:      raw,
		SafeMode: safeMode,
	}
}

func applySafeModeBoards(boards []*domain.Board, safeMode bool) {
	if !safeMode {
		return
	}
	for _, board := range boards {
		applySafeModeBoard(board, safeMode)
	}
}

func applySafeModeBoard(board *domain.Board, safeMode bool) {
	if board == nil || !safeMode {
		return
	}
	if board.TitleModerated != nil {
		board.Title = *board.TitleModerated
	}
	if board.CommentModerated != nil {
		board.Comment = board.CommentModerated
	}
}

func newEditableBoardResponse(board *domain.Board) EditableBoardResponse {
	raw := cloneBoard(board)
	safeMode := cloneBoard(board)
	applySafeModeBoard(safeMode, true)
	return EditableBoardResponse{
		Raw:      raw,
		SafeMode: safeMode,
	}
}

func applySafeModeTasks(tasks []*domain.Task, safeMode bool) {
	if !safeMode {
		return
	}
	for _, task := range tasks {
		applySafeModeTask(task, safeMode)
	}
}

func applySafeModeTask(task *domain.Task, safeMode bool) {
	if task == nil || !safeMode {
		return
	}
	if task.TitleModerated != nil {
		task.Title = *task.TitleModerated
	}
	if task.DescriptionModerated != nil {
		task.Description = task.DescriptionModerated
	}
	if task.CommentModerated != nil {
		task.Comment = task.CommentModerated
	}
}

func newEditableTaskResponse(task *domain.Task) EditableTaskResponse {
	raw := cloneTask(task)
	safeMode := cloneTask(task)
	applySafeModeTask(safeMode, true)
	return EditableTaskResponse{
		Raw:      raw,
		SafeMode: safeMode,
	}
}

func (h *ProjectHandler) applySafeModeTasksForViewer(tasks []*domain.Task, safeMode bool, userID uuid.UUID) {
	if !safeMode {
		return
	}
	for _, task := range tasks {
		h.applySafeModeTaskForViewer(task, safeMode, userID)
	}
}

func (h *ProjectHandler) applySafeModeTaskForViewer(task *domain.Task, safeMode bool, userID uuid.UUID) {
	if task == nil || !safeMode {
		return
	}
	if h.viewerCanSeeRawTask(userID, task.ID) {
		return
	}
	applySafeModeTask(task, true)
}

func (h *ProjectHandler) allowRawTaskForViewer(userID, taskID uuid.UUID) {
	if h == nil || userID == uuid.Nil || taskID == uuid.Nil {
		return
	}
	h.taskRawVisibilityMu.Lock()
	defer h.taskRawVisibilityMu.Unlock()
	if h.taskRawVisibility == nil {
		h.taskRawVisibility = make(map[uuid.UUID]map[uuid.UUID]time.Time)
	}
	tasks := h.taskRawVisibility[userID]
	if tasks == nil {
		tasks = make(map[uuid.UUID]time.Time)
		h.taskRawVisibility[userID] = tasks
	}
	tasks[taskID] = time.Now().Add(taskRawVisibilityTTL)
}

func (h *ProjectHandler) viewerCanSeeRawTask(userID, taskID uuid.UUID) bool {
	if h == nil || userID == uuid.Nil || taskID == uuid.Nil {
		return false
	}
	h.taskRawVisibilityMu.Lock()
	defer h.taskRawVisibilityMu.Unlock()
	tasks := h.taskRawVisibility[userID]
	if tasks == nil {
		return false
	}
	expiresAt, ok := tasks[taskID]
	if !ok {
		return false
	}
	if !expiresAt.After(time.Now()) {
		delete(tasks, taskID)
		if len(tasks) == 0 {
			delete(h.taskRawVisibility, userID)
		}
		return false
	}
	return true
}

func applySafeModeColumns(columns []*domain.Column, safeMode bool) {
	if !safeMode {
		return
	}
	for _, column := range columns {
		applySafeModeColumn(column, safeMode)
	}
}

func applySafeModeColumn(column *domain.Column, safeMode bool) {
	if column == nil || !safeMode {
		return
	}
	if column.TitleModerated != nil {
		column.Title = *column.TitleModerated
	}
	if column.CommentModerated != nil {
		column.Comment = column.CommentModerated
	}
}

func newEditableColumnResponse(column *domain.Column) EditableColumnResponse {
	raw := cloneColumn(column)
	safeMode := cloneColumn(column)
	applySafeModeColumn(safeMode, true)
	return EditableColumnResponse{
		Raw:      raw,
		SafeMode: safeMode,
	}
}

func cloneProject(project *domain.Project) *domain.Project {
	if project == nil {
		return nil
	}
	copy := *project
	return &copy
}

func cloneBoard(board *domain.Board) *domain.Board {
	if board == nil {
		return nil
	}
	copy := *board
	return &copy
}

func cloneTask(task *domain.Task) *domain.Task {
	if task == nil {
		return nil
	}
	copy := *task
	return &copy
}

func cloneColumn(column *domain.Column) *domain.Column {
	if column == nil {
		return nil
	}
	copy := *column
	return &copy
}

func taskMovedEventData(req MoveTaskRequest) map[string]interface{} {
	return map[string]interface{}{
		"to_column_id": req.ToColumnID,
		"column_id":    req.ToColumnID,
		"ordered_ids":  req.OrderedIDs,
		"position":     req.Position,
	}
}

func (h *ProjectHandler) waitForProjectModeration(ctx context.Context, projectID uuid.UUID, userID uuid.UUID, current *domain.Project) (*domain.Project, error) {
	if h == nil || h.uc == nil || !projectHasPendingModeration(current) {
		return current, nil
	}
	done := h.beginPendingModeration(projectID, userID)
	defer done()
	latest := current
	err := waitForModeration(ctx, func(ctx context.Context) (bool, error) {
		project, err := h.uc.GetProject(ctx, projectID, userID)
		if err != nil {
			return false, err
		}
		latest = project
		return !projectHasPendingModeration(project), nil
	})
	return latest, err
}

func (h *ProjectHandler) waitForProjectAvatarModeration(ctx context.Context, projectID uuid.UUID, userID uuid.UUID, current *domain.Project) (*domain.Project, error) {
	if h == nil || h.uc == nil || current == nil || !current.AvatarModerationPending {
		return current, nil
	}
	latest := current
	err := waitForModeration(ctx, func(ctx context.Context) (bool, error) {
		project, err := h.uc.GetProject(ctx, projectID, userID)
		if err != nil {
			return false, err
		}
		latest = project
		return !project.AvatarModerationPending, nil
	})
	return latest, err
}

func (h *ProjectHandler) waitForBoardModeration(ctx context.Context, projectID, boardID, userID uuid.UUID, current *domain.Board) (*domain.Board, error) {
	if h == nil || h.bc == nil || !boardHasPendingModeration(current) {
		return current, nil
	}
	done := h.beginPendingModeration(boardID, userID)
	defer done()
	latest := current
	err := waitForModeration(ctx, func(ctx context.Context) (bool, error) {
		board, err := h.bc.GetBoard(ctx, boardID, projectID, userID)
		if err != nil {
			return false, err
		}
		latest = board
		return !boardHasPendingModeration(board), nil
	})
	return latest, err
}

func (h *ProjectHandler) waitForColumnModeration(ctx context.Context, projectID, boardID, columnID, userID uuid.UUID, current *domain.Column) (*domain.Column, error) {
	if h == nil || h.cc == nil || !columnHasPendingModeration(current) {
		return current, nil
	}
	done := h.beginPendingModeration(columnID, userID)
	defer done()
	latest := current
	err := waitForModeration(ctx, func(ctx context.Context) (bool, error) {
		column, err := h.cc.GetColumn(ctx, columnID, boardID, projectID, userID)
		if err != nil {
			return false, err
		}
		latest = column
		return !columnHasPendingModeration(column), nil
	})
	return latest, err
}

func (h *ProjectHandler) waitForTaskModeration(ctx context.Context, projectID, boardID, taskID, userID uuid.UUID, current *domain.Task) (*domain.Task, error) {
	if h == nil || h.tc == nil || !taskHasPendingModeration(current) {
		return current, nil
	}
	done := h.beginPendingModeration(taskID, userID)
	defer done()
	latest := current
	err := waitForModeration(ctx, func(ctx context.Context) (bool, error) {
		task, err := h.tc.GetTask(ctx, taskID, boardID, projectID, userID)
		if err != nil {
			return false, err
		}
		latest = task
		return !taskHasPendingModeration(task), nil
	})
	return latest, err
}

func (h *ProjectHandler) waitForProjectFilesModeration(ctx context.Context, projectID uuid.UUID, userID uuid.UUID, current []*domain.ProjectFile) ([]*domain.ProjectFile, error) {
	if h == nil || h.uc == nil || !projectFilesHavePendingModeration(current) {
		return current, nil
	}
	latest := current
	err := waitForModeration(ctx, func(ctx context.Context) (bool, error) {
		files, err := h.uc.ListFiles(ctx, projectID, userID)
		if err != nil {
			return false, err
		}
		latest = files
		return !projectFilesHavePendingModeration(files), nil
	})
	return latest, err
}

func (h *ProjectHandler) waitForBoardFilesModeration(ctx context.Context, boardID, userID uuid.UUID, current []*domain.BoardFile) ([]*domain.BoardFile, error) {
	if h == nil || h.bc == nil || !boardFilesHavePendingModeration(current) {
		return current, nil
	}
	latest := current
	err := waitForModeration(ctx, func(ctx context.Context) (bool, error) {
		files, err := h.bc.ListBoardFiles(ctx, boardID, userID)
		if err != nil {
			return false, err
		}
		latest = files
		return !boardFilesHavePendingModeration(files), nil
	})
	return latest, err
}

func (h *ProjectHandler) waitForTaskFilesModeration(ctx context.Context, taskID, userID uuid.UUID, current []*domain.TaskFile) ([]*domain.TaskFile, error) {
	if h == nil || h.tc == nil || !taskFilesHavePendingModeration(current) {
		return current, nil
	}
	latest := current
	err := waitForModeration(ctx, func(ctx context.Context) (bool, error) {
		files, err := h.tc.ListTaskFiles(ctx, taskID, userID)
		if err != nil {
			return false, err
		}
		latest = files
		return !taskFilesHavePendingModeration(files), nil
	})
	return latest, err
}

func (h *ProjectHandler) waitForProjectFileModeration(ctx context.Context, projectID uuid.UUID, userID uuid.UUID, current *domain.ProjectFile) (*domain.ProjectFile, error) {
	if current == nil || !current.ModerationPending {
		return current, nil
	}
	latest := current
	err := waitForModeration(ctx, func(ctx context.Context) (bool, error) {
		files, err := h.uc.ListFiles(ctx, projectID, userID)
		if err != nil {
			return false, err
		}
		file, ok := findProjectFileByID(files, current.ID)
		if ok {
			latest = file
			return !file.ModerationPending, nil
		}
		return false, nil
	})
	return latest, err
}

func (h *ProjectHandler) waitForBoardFileModeration(ctx context.Context, boardID, userID uuid.UUID, current *domain.BoardFile) (*domain.BoardFile, error) {
	if current == nil || !current.ModerationPending {
		return current, nil
	}
	latest := current
	err := waitForModeration(ctx, func(ctx context.Context) (bool, error) {
		files, err := h.bc.ListBoardFiles(ctx, boardID, userID)
		if err != nil {
			return false, err
		}
		file, ok := findBoardFileByID(files, current.ID)
		if ok {
			latest = file
			return !file.ModerationPending, nil
		}
		return false, nil
	})
	return latest, err
}

func (h *ProjectHandler) waitForTaskFileModeration(ctx context.Context, taskID, userID uuid.UUID, current *domain.TaskFile) (*domain.TaskFile, error) {
	if current == nil || !current.ModerationPending {
		return current, nil
	}
	latest := current
	err := waitForModeration(ctx, func(ctx context.Context) (bool, error) {
		files, err := h.tc.ListTaskFiles(ctx, taskID, userID)
		if err != nil {
			return false, err
		}
		file, ok := findTaskFileByID(files, current.ID)
		if ok {
			latest = file
			return !file.ModerationPending, nil
		}
		return false, nil
	})
	return latest, err
}

func (h *ProjectHandler) beginPendingModeration(entityID, actorID uuid.UUID) func() {
	if h == nil || entityID == uuid.Nil || actorID == uuid.Nil {
		return func() {}
	}
	h.pendingModerationMu.Lock()
	if h.pendingModeration == nil {
		h.pendingModeration = make(map[uuid.UUID]map[uuid.UUID]int)
	}
	actors := h.pendingModeration[entityID]
	if actors == nil {
		actors = make(map[uuid.UUID]int)
		h.pendingModeration[entityID] = actors
	}
	actors[actorID]++
	h.pendingModerationMu.Unlock()

	var once sync.Once
	return func() {
		once.Do(func() {
			h.pendingModerationMu.Lock()
			defer h.pendingModerationMu.Unlock()
			actors := h.pendingModeration[entityID]
			if actors == nil {
				return
			}
			actors[actorID]--
			if actors[actorID] <= 0 {
				delete(actors, actorID)
			}
			if len(actors) == 0 {
				delete(h.pendingModeration, entityID)
			}
		})
	}
}

func (h *ProjectHandler) moderationEventActorID(event moderation.AppliedEvent) uuid.UUID {
	if h == nil || event.EntityID == uuid.Nil || event.ActorID == uuid.Nil {
		return uuid.Nil
	}
	h.pendingModerationMu.RLock()
	defer h.pendingModerationMu.RUnlock()
	actors := h.pendingModeration[event.EntityID]
	if actors == nil || actors[event.ActorID] <= 0 {
		return uuid.Nil
	}
	return event.ActorID
}

func waitForModeration(ctx context.Context, poll func(context.Context) (bool, error)) error {
	deadline := time.Now().Add(moderationWaitTimeout)
	for time.Now().Before(deadline) {
		wait := moderationPollInterval
		if until := time.Until(deadline); until < wait {
			wait = until
		}
		timer := time.NewTimer(wait)
		select {
		case <-ctx.Done():
			timer.Stop()
			return ctx.Err()
		case <-timer.C:
		}

		done, err := poll(ctx)
		if err != nil {
			return err
		}
		if done {
			return nil
		}
	}
	return nil
}

func projectHasPendingModeration(project *domain.Project) bool {
	if project == nil {
		return false
	}
	return hasPendingModerationText(project.Title, project.TitleModerated) ||
		hasPendingModerationOptional(project.Comment, project.CommentModerated) ||
		project.AvatarModerationPending ||
		projectFilesHavePendingModeration(project.Files)
}

func boardHasPendingModeration(board *domain.Board) bool {
	if board == nil {
		return false
	}
	return hasPendingModerationText(board.Title, board.TitleModerated) ||
		hasPendingModerationOptional(board.Comment, board.CommentModerated) ||
		boardFilesHavePendingModeration(board.Files)
}

func columnHasPendingModeration(column *domain.Column) bool {
	if column == nil {
		return false
	}
	return hasPendingModerationText(column.Title, column.TitleModerated) ||
		hasPendingModerationOptional(column.Comment, column.CommentModerated)
}

func taskHasPendingModeration(task *domain.Task) bool {
	if task == nil {
		return false
	}
	return hasPendingModerationText(task.Title, task.TitleModerated) ||
		hasPendingModerationOptional(task.Description, task.DescriptionModerated) ||
		hasPendingModerationOptional(task.Comment, task.CommentModerated) ||
		taskFilesHavePendingModeration(task.Files)
}

func projectFilesHavePendingModeration(files []*domain.ProjectFile) bool {
	for _, file := range files {
		if file != nil && file.ModerationPending {
			return true
		}
	}
	return false
}

func boardFilesHavePendingModeration(files []*domain.BoardFile) bool {
	for _, file := range files {
		if file != nil && file.ModerationPending {
			return true
		}
	}
	return false
}

func taskFilesHavePendingModeration(files []*domain.TaskFile) bool {
	for _, file := range files {
		if file != nil && file.ModerationPending {
			return true
		}
	}
	return false
}

func findProjectFileByID(files []*domain.ProjectFile, fileID uuid.UUID) (*domain.ProjectFile, bool) {
	for _, file := range files {
		if file != nil && file.ID == fileID {
			return file, true
		}
	}
	return nil, false
}

func findBoardFileByID(files []*domain.BoardFile, fileID uuid.UUID) (*domain.BoardFile, bool) {
	for _, file := range files {
		if file != nil && file.ID == fileID {
			return file, true
		}
	}
	return nil, false
}

func findTaskFileByID(files []*domain.TaskFile, fileID uuid.UUID) (*domain.TaskFile, bool) {
	for _, file := range files {
		if file != nil && file.ID == fileID {
			return file, true
		}
	}
	return nil, false
}

func hasPendingModerationText(raw string, moderated *string) bool {
	return strings.TrimSpace(raw) != "" && moderated == nil
}

func hasPendingModerationOptional(raw *string, moderated *string) bool {
	return raw != nil && strings.TrimSpace(*raw) != "" && moderated == nil
}

func (h *ProjectHandler) enqueueProjectModeration(ctx context.Context, projectID uuid.UUID, title string, comment *string, cause string) {
	if h == nil || h.moderation == nil || projectID == uuid.Nil {
		return
	}
	if strings.TrimSpace(title) != "" {
		h.publishModerationJob(ctx, moderation.Job{
			SourceService: "project-service",
			EntityType:    moderation.EntityTypeProject,
			EntityID:      projectID.String(),
			FieldName:     moderation.FieldProjectTitle,
			Text:          title,
			Cause:         cause,
		})
	}
	if comment != nil && strings.TrimSpace(*comment) != "" {
		h.publishModerationJob(ctx, moderation.Job{
			SourceService: "project-service",
			EntityType:    moderation.EntityTypeProject,
			EntityID:      projectID.String(),
			FieldName:     moderation.FieldProjectComment,
			Text:          *comment,
			Cause:         cause,
		})
	}
}

func (h *ProjectHandler) enqueueBoardModeration(ctx context.Context, boardID uuid.UUID, title string, comment *string, cause string) {
	if h == nil || h.moderation == nil || boardID == uuid.Nil {
		return
	}
	if strings.TrimSpace(title) != "" {
		h.publishModerationJob(ctx, moderation.Job{
			SourceService: "project-service",
			EntityType:    moderation.EntityTypeBoard,
			EntityID:      boardID.String(),
			FieldName:     moderation.FieldBoardTitle,
			Text:          title,
			Cause:         cause,
		})
	}
	if comment != nil && strings.TrimSpace(*comment) != "" {
		h.publishModerationJob(ctx, moderation.Job{
			SourceService: "project-service",
			EntityType:    moderation.EntityTypeBoard,
			EntityID:      boardID.String(),
			FieldName:     moderation.FieldBoardComment,
			Text:          *comment,
			Cause:         cause,
		})
	}
}

func (h *ProjectHandler) enqueueTaskModeration(ctx context.Context, taskID uuid.UUID, title string, description *string, comment *string, cause string) {
	if h == nil || h.moderation == nil || taskID == uuid.Nil {
		return
	}
	if strings.TrimSpace(title) != "" {
		h.publishModerationJob(ctx, moderation.Job{
			SourceService: "project-service",
			EntityType:    moderation.EntityTypeTask,
			EntityID:      taskID.String(),
			FieldName:     moderation.FieldTaskTitle,
			Text:          title,
			Cause:         cause,
		})
	}
	if description != nil && strings.TrimSpace(*description) != "" {
		h.publishModerationJob(ctx, moderation.Job{
			SourceService: "project-service",
			EntityType:    moderation.EntityTypeTask,
			EntityID:      taskID.String(),
			FieldName:     moderation.FieldTaskDesc,
			Text:          *description,
			Cause:         cause,
		})
	}
	if comment != nil && strings.TrimSpace(*comment) != "" {
		h.publishModerationJob(ctx, moderation.Job{
			SourceService: "project-service",
			EntityType:    moderation.EntityTypeTask,
			EntityID:      taskID.String(),
			FieldName:     moderation.FieldTaskComment,
			Text:          *comment,
			Cause:         cause,
		})
	}
}

func (h *ProjectHandler) enqueueColumnModeration(ctx context.Context, columnID uuid.UUID, title string, comment *string, cause string) {
	if h == nil || h.moderation == nil || columnID == uuid.Nil {
		return
	}
	if strings.TrimSpace(title) != "" {
		h.publishModerationJob(ctx, moderation.Job{
			SourceService: "project-service",
			EntityType:    moderation.EntityTypeColumn,
			EntityID:      columnID.String(),
			FieldName:     moderation.FieldColumnTitle,
			Text:          title,
			Cause:         cause,
		})
	}
	if comment != nil && strings.TrimSpace(*comment) != "" {
		h.publishModerationJob(ctx, moderation.Job{
			SourceService: "project-service",
			EntityType:    moderation.EntityTypeColumn,
			EntityID:      columnID.String(),
			FieldName:     moderation.FieldColumnComment,
			Text:          *comment,
			Cause:         cause,
		})
	}
}

func (h *ProjectHandler) enqueueProjectAvatarModeration(ctx context.Context, projectID uuid.UUID, imageHash *string, cause string) {
	h.enqueueImageModeration(ctx, moderation.EntityTypeProject, projectID, moderation.FieldProjectAvatar, imageHash, cause)
}

func (h *ProjectHandler) enqueueProjectFileModeration(ctx context.Context, fileID uuid.UUID, imageHash *string, cause string) {
	h.enqueueImageModeration(ctx, moderation.EntityTypeProjectFile, fileID, moderation.FieldProjectFile, imageHash, cause)
}

func (h *ProjectHandler) enqueueBoardFileModeration(ctx context.Context, fileID uuid.UUID, imageHash *string, cause string) {
	h.enqueueImageModeration(ctx, moderation.EntityTypeBoardFile, fileID, moderation.FieldBoardFile, imageHash, cause)
}

func (h *ProjectHandler) enqueueTaskFileModeration(ctx context.Context, fileID uuid.UUID, imageHash *string, cause string) {
	h.enqueueImageModeration(ctx, moderation.EntityTypeTaskFile, fileID, moderation.FieldTaskFile, imageHash, cause)
}

func (h *ProjectHandler) enqueueImageModeration(ctx context.Context, entityType string, entityID uuid.UUID, fieldName string, imageHash *string, cause string) {
	if h == nil || h.moderation == nil || entityID == uuid.Nil || imageHash == nil {
		return
	}
	hash := strings.TrimSpace(*imageHash)
	if hash == "" {
		return
	}
	h.publishModerationJob(ctx, moderation.Job{
		SourceService: "project-service",
		EntityType:    entityType,
		EntityID:      entityID.String(),
		FieldName:     fieldName,
		PayloadType:   moderation.PayloadTypeImage,
		ImageHash:     hash,
		Cause:         cause,
	})
}

func (h *ProjectHandler) publishModerationJob(ctx context.Context, job moderation.Job) {
	if h == nil || h.moderation == nil {
		return
	}
	job.Metadata = moderationJobMetadata(ctx, job.Metadata)
	go func(job moderation.Job) {
		publishCtx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
		defer cancel()
		if ctx != nil {
			if deadline, ok := ctx.Deadline(); ok {
				if remaining := time.Until(deadline); remaining > 0 && remaining < 2*time.Second {
					publishCtx, cancel = context.WithTimeout(context.Background(), remaining)
					defer cancel()
				}
			}
		}
		_ = h.moderation.Publish(publishCtx, job)
	}(job)
}

func moderationJobMetadata(ctx context.Context, metadata map[string]string) map[string]string {
	userID, ok := requestUserIDFromContext(ctx)
	if len(metadata) == 0 && (!ok || userID == uuid.Nil) {
		return nil
	}
	merged := make(map[string]string, len(metadata)+1)
	for key, value := range metadata {
		merged[key] = value
	}
	if ok && userID != uuid.Nil {
		merged[moderation.MetadataUserID] = userID.String()
	}
	return merged
}

func parseNullableUUIDPtr(raw *string) (*uuid.UUID, bool, error) {
	if raw == nil {
		return nil, false, nil
	}
	trimmed := strings.TrimSpace(*raw)
	if trimmed == "" {
		return nil, true, nil
	}
	parsed, err := uuid.Parse(trimmed)
	if err != nil {
		return nil, true, err
	}
	return &parsed, true, nil
}

func parseNullableTimePtr(raw *string) (*time.Time, bool, error) {
	if raw == nil {
		return nil, false, nil
	}
	trimmed := strings.TrimSpace(*raw)
	if trimmed == "" {
		return nil, true, nil
	}
	parsed, err := time.Parse(time.RFC3339, trimmed)
	if err != nil {
		return nil, true, err
	}
	return &parsed, true, nil
}

func parseUUIDList(values []string) ([]uuid.UUID, error) {
	if len(values) == 0 {
		return nil, nil
	}
	result := make([]uuid.UUID, 0, len(values))
	for _, raw := range values {
		parsed, err := uuid.Parse(raw)
		if err != nil {
			return nil, err
		}
		result = append(result, parsed)
	}
	return result, nil
}

func parseUUIDListQueryParam(values []string) ([]uuid.UUID, error) {
	if len(values) == 0 {
		return nil, nil
	}
	flattened := make([]string, 0, len(values))
	for _, item := range values {
		parts := strings.Split(item, ",")
		for _, part := range parts {
			trimmed := strings.TrimSpace(part)
			if trimmed == "" {
				continue
			}
			flattened = append(flattened, trimmed)
		}
	}
	if len(flattened) == 0 {
		return nil, nil
	}
	return parseUUIDList(flattened)
}

func parseBoolQueryParam(r *http.Request, key string) (bool, error) {
	if r == nil {
		return false, nil
	}
	raw := strings.TrimSpace(r.URL.Query().Get(key))
	if raw == "" {
		return false, nil
	}
	parsed, err := strconv.ParseBool(raw)
	if err != nil {
		return false, err
	}
	return parsed, nil
}

func copyWithLimit(dst io.Writer, src io.Reader, limit int64) (int64, error) {
	limited := io.LimitReader(src, limit+1)
	written, err := io.Copy(dst, limited)
	if written > limit {
		return written, domain.ErrTooLarge
	}
	return written, err
}

func downloadFileName(file *domain.ProjectFile) string {
	ext := extensionForMIME(file.FileType)
	name := file.ID.String()
	if ext == "" {
		return name
	}
	return name + ext
}

func downloadBoardFileName(file *domain.BoardFile) string {
	ext := extensionForMIME(file.FileType)
	name := file.ID.String()
	if ext == "" {
		return name
	}
	return name + ext
}

func downloadTaskFileName(file *domain.TaskFile) string {
	ext := extensionForMIME(file.FileType)
	name := file.ID.String()
	if ext == "" {
		return name
	}
	return name + ext
}

func toStatusPointer(status map[string]interface{}) *map[string]interface{} {
	if status == nil {
		return nil
	}
	return &status
}

func toStylePointer(style map[string]interface{}) *map[string]interface{} {
	if style == nil {
		return nil
	}
	return &style
}

func extensionForMIME(mimeType string) string {
	switch strings.ToLower(mimeType) {
	case "image/jpeg":
		return ".jpg"
	case "image/png":
		return ".png"
	case "image/heic":
		return ".heic"
	case "application/pdf":
		return ".pdf"
	case "image/svg+xml":
		return ".svg"
	case "application/zip":
		return ".zip"
	case "application/json":
		return ".json"
	case "application/x-yaml":
		return ".yaml"
	case "text/markdown":
		return ".md"
	case "text/plain":
		return ".txt"
	default:
		return ""
	}
}
