package app

import (
	"context"
	"errors"
	"reflect"
	"sort"
	"strings"
	"time"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
	"project-service-main/internal/ports"
)

const (
	dwhWorkflowProfile  = "dwh_pipeline"
	dwhDomainProfile    = "dwh"
	dwhBootstrapVersion = "dwh_v1"
	maxDWHQualityHints  = 50
)

type DWHUseCase struct {
	projectRepo  ports.ProjectRepository
	boardRepo    ports.BoardRepository
	columnRepo   ports.ColumnRepository
	featureStore ports.ProjectFeatureStore
	boardUC      *BoardUseCase
	columnUC     *ColumnUseCase
}

type DWHProjectInsights struct {
	ProjectID             uuid.UUID           `json:"project_id"`
	Detected              bool                `json:"detected"`
	DetectionScore        int                 `json:"detection_score"`
	DetectionSignals      []string            `json:"detection_signals,omitempty"`
	ArchitectureLayers    []string            `json:"architecture_layers,omitempty"`
	DerivedSignals        []string            `json:"derived_signals,omitempty"`
	ProjectState          string              `json:"project_state,omitempty"`
	ProjectStatusKeys     []string            `json:"project_status_keys,omitempty"`
	BoardCount            int                 `json:"board_count"`
	TaskCount             int                 `json:"task_count"`
	OpenTaskCount         int                 `json:"open_task_count"`
	DoneTaskCount         int                 `json:"done_task_count"`
	MemberCount           int                 `json:"member_count"`
	WorkflowCoverage      int                 `json:"workflow_coverage"`
	MissingWorkflowStages []string            `json:"missing_workflow_stages,omitempty"`
	Stages                []*DWHWorkflowStage `json:"stages,omitempty"`
	QualityHints          []*DWHQualityHint   `json:"quality_hints,omitempty"`
}

type DWHWorkflowStage struct {
	StageKey       string     `json:"stage_key"`
	StageTitle     string     `json:"stage_title"`
	Present        bool       `json:"present"`
	BoardID        *uuid.UUID `json:"board_id,omitempty"`
	BoardTitle     string     `json:"board_title,omitempty"`
	Columns        []string   `json:"columns,omitempty"`
	MissingColumns []string   `json:"missing_columns,omitempty"`
}

type DWHQualityHint struct {
	Code            string   `json:"code"`
	Severity        string   `json:"severity"`
	Title           string   `json:"title"`
	Description     string   `json:"description"`
	SuggestedAction string   `json:"suggested_action,omitempty"`
	RelatedStage    string   `json:"related_stage,omitempty"`
	MissingItems    []string `json:"missing_items,omitempty"`
}

type DWHBootstrapInput struct {
	ProjectID uuid.UUID
	UserID    uuid.UUID
	Force     bool
}

type DWHBootstrapBoard struct {
	StageKey   string    `json:"stage_key"`
	BoardID    uuid.UUID `json:"board_id"`
	BoardTitle string    `json:"board_title"`
}

type DWHBootstrapResult struct {
	ProjectID            uuid.UUID              `json:"project_id"`
	Detected             bool                   `json:"detected"`
	Forced               bool                   `json:"forced"`
	DetectionSignals     []string               `json:"detection_signals,omitempty"`
	CreatedBoards        []*domain.Board        `json:"created_boards,omitempty"`
	ReusedBoards         []*DWHBootstrapBoard   `json:"reused_boards,omitempty"`
	CreatedColumns       []*domain.Column       `json:"created_columns,omitempty"`
	UpdatedBoardIDs      []uuid.UUID            `json:"updated_board_ids,omitempty"`
	UpdatedColumnIDs     []uuid.UUID            `json:"updated_column_ids,omitempty"`
	ProjectStatusApplied bool                   `json:"project_status_applied"`
	ProjectStatus        map[string]interface{} `json:"project_status,omitempty"`
}

type dwhBoardBlueprint struct {
	StageKey    string
	Title       string
	Description string
	Aliases     []string
	Status      map[string]interface{}
	Columns     []dwhColumnBlueprint
}

type dwhColumnBlueprint struct {
	PhaseKey string
	Title    string
	Aliases  []string
	Color    map[string]interface{}
	Status   map[string]interface{}
}

type dwhStageAssessment struct {
	Blueprint      dwhBoardBlueprint
	Board          *domain.Board
	Columns        []*domain.Column
	MissingColumns []string
}

type dwhProjectSnapshot struct {
	Project            *domain.Project
	Features           map[string]interface{}
	Detected           bool
	DetectionScore     int
	DetectionSignals   []string
	ArchitectureLayers []string
	DerivedSignals     []string
	ProjectState       string
	ProjectStatusKeys  []string
	BoardCount         int
	TaskCount          int
	OpenTaskCount      int
	DoneTaskCount      int
	MemberCount        int
	Stages             []*dwhStageAssessment
	MissingWorkflow    []string
	WorkflowCoverage   int
	QualityHints       []*DWHQualityHint
}

var dwhWorkflowBlueprints = []dwhBoardBlueprint{
	{
		StageKey:    "sources_contracts",
		Title:       "DWH Sources & Contracts",
		Description: "Source systems, contracts, schemas and extraction readiness for the warehouse.",
		Aliases:     []string{"sources contracts", "source contracts", "sources", "contracts"},
		Status: map[string]interface{}{
			"type":           defaultBoardType,
			"workflow":       dwhWorkflowProfile,
			"domain_profile": dwhDomainProfile,
			"dwh_stage":      "sources_contracts",
			"autogenerated":  true,
		},
		Columns: []dwhColumnBlueprint{
			{PhaseKey: "backlog", Title: "Backlog", Aliases: []string{"backlog", "queue"}, Color: map[string]interface{}{"background": "#f3f4f6", "badge": "backlog"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "backlog", "phase": "backlog", "is_backlog": true}},
			{PhaseKey: "discovery", Title: "Discovery", Aliases: []string{"discovery"}, Color: map[string]interface{}{"background": "#dbeafe", "badge": "analysis"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "discovery", "phase": "discovery"}},
			{PhaseKey: "contract_ready", Title: "Contract Ready", Aliases: []string{"contract ready", "contracts ready", "contract"}, Color: map[string]interface{}{"background": "#fde68a", "badge": "contract"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "contract_ready", "phase": "contract_ready"}},
			{PhaseKey: "scheduled", Title: "Scheduled", Aliases: []string{"scheduled"}, Color: map[string]interface{}{"background": "#e9d5ff", "badge": "schedule"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "scheduled", "phase": "scheduled"}},
			{PhaseKey: "done", Title: "Done", Aliases: []string{"done", "ready"}, Color: map[string]interface{}{"background": "#dcfce7", "badge": "done"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "done", "phase": "done", "is_done": true}},
		},
	},
	{
		StageKey:    "ingestion",
		Title:       "DWH Ingestion",
		Description: "Extract, load and validate ingestion pipelines into the warehouse landing zone.",
		Aliases:     []string{"ingestion", "extract load", "landing"},
		Status: map[string]interface{}{
			"type":           defaultBoardType,
			"workflow":       dwhWorkflowProfile,
			"domain_profile": dwhDomainProfile,
			"dwh_stage":      "ingestion",
			"autogenerated":  true,
		},
		Columns: []dwhColumnBlueprint{
			{PhaseKey: "backlog", Title: "Backlog", Aliases: []string{"backlog", "queue"}, Color: map[string]interface{}{"background": "#f3f4f6", "badge": "backlog"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "backlog", "phase": "backlog", "is_backlog": true}},
			{PhaseKey: "extract", Title: "Extract", Aliases: []string{"extract"}, Color: map[string]interface{}{"background": "#dbeafe", "badge": "extract"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "extract", "phase": "extract"}},
			{PhaseKey: "load", Title: "Load", Aliases: []string{"load"}, Color: map[string]interface{}{"background": "#fde68a", "badge": "load"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "load", "phase": "load"}},
			{PhaseKey: "validate", Title: "Validate", Aliases: []string{"validate", "validation"}, Color: map[string]interface{}{"background": "#e9d5ff", "badge": "validate"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "validate", "phase": "validate"}},
			{PhaseKey: "done", Title: "Done", Aliases: []string{"done", "ready"}, Color: map[string]interface{}{"background": "#dcfce7", "badge": "done"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "done", "phase": "done", "is_done": true}},
		},
	},
	{
		StageKey:    "transform_modeling",
		Title:       "DWH Transform & Modeling",
		Description: "Transformations, marts, semantic models and SQL quality gates.",
		Aliases:     []string{"transform modeling", "transformation", "modeling", "transform"},
		Status: map[string]interface{}{
			"type":           defaultBoardType,
			"workflow":       dwhWorkflowProfile,
			"domain_profile": dwhDomainProfile,
			"dwh_stage":      "transform_modeling",
			"autogenerated":  true,
		},
		Columns: []dwhColumnBlueprint{
			{PhaseKey: "backlog", Title: "Backlog", Aliases: []string{"backlog", "queue"}, Color: map[string]interface{}{"background": "#f3f4f6", "badge": "backlog"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "backlog", "phase": "backlog", "is_backlog": true}},
			{PhaseKey: "modeling", Title: "Modeling", Aliases: []string{"modeling", "transform", "sql"}, Color: map[string]interface{}{"background": "#dbeafe", "badge": "model"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "modeling", "phase": "modeling"}},
			{PhaseKey: "review", Title: "Review", Aliases: []string{"review"}, Color: map[string]interface{}{"background": "#fde68a", "badge": "review"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "review", "phase": "review"}},
			{PhaseKey: "qa", Title: "QA", Aliases: []string{"qa", "test"}, Color: map[string]interface{}{"background": "#e9d5ff", "badge": "qa"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "qa", "phase": "qa"}},
			{PhaseKey: "done", Title: "Done", Aliases: []string{"done", "ready"}, Color: map[string]interface{}{"background": "#dcfce7", "badge": "done"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "done", "phase": "done", "is_done": true}},
		},
	},
	{
		StageKey:    "quality_observability",
		Title:       "DWH Quality & Observability",
		Description: "Checks, observability, lineage gaps and incident review for the warehouse platform.",
		Aliases:     []string{"quality observability", "quality", "observability", "monitoring"},
		Status: map[string]interface{}{
			"type":           defaultBoardType,
			"workflow":       dwhWorkflowProfile,
			"domain_profile": dwhDomainProfile,
			"dwh_stage":      "quality_observability",
			"autogenerated":  true,
		},
		Columns: []dwhColumnBlueprint{
			{PhaseKey: "backlog", Title: "Backlog", Aliases: []string{"backlog", "queue"}, Color: map[string]interface{}{"background": "#f3f4f6", "badge": "backlog"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "backlog", "phase": "backlog", "is_backlog": true}},
			{PhaseKey: "checks_design", Title: "Checks Design", Aliases: []string{"checks design", "quality checks", "dq"}, Color: map[string]interface{}{"background": "#dbeafe", "badge": "checks"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "checks_design", "phase": "checks_design"}},
			{PhaseKey: "monitoring", Title: "Monitoring", Aliases: []string{"monitoring", "observability", "monitor"}, Color: map[string]interface{}{"background": "#fde68a", "badge": "monitor"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "monitoring", "phase": "monitoring"}},
			{PhaseKey: "incident_review", Title: "Incident Review", Aliases: []string{"incident review", "incident"}, Color: map[string]interface{}{"background": "#fecaca", "badge": "incident"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "incident_review", "phase": "incident_review"}},
			{PhaseKey: "done", Title: "Done", Aliases: []string{"done", "ready"}, Color: map[string]interface{}{"background": "#dcfce7", "badge": "done"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "done", "phase": "done", "is_done": true}},
		},
	},
	{
		StageKey:    "release_support",
		Title:       "DWH Release & Support",
		Description: "Release preparation, production rollout, post-release observation and support.",
		Aliases:     []string{"release support", "release", "support"},
		Status: map[string]interface{}{
			"type":           defaultBoardType,
			"workflow":       dwhWorkflowProfile,
			"domain_profile": dwhDomainProfile,
			"dwh_stage":      "release_support",
			"autogenerated":  true,
		},
		Columns: []dwhColumnBlueprint{
			{PhaseKey: "backlog", Title: "Backlog", Aliases: []string{"backlog", "queue"}, Color: map[string]interface{}{"background": "#f3f4f6", "badge": "backlog"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "backlog", "phase": "backlog", "is_backlog": true}},
			{PhaseKey: "release_prep", Title: "Release Prep", Aliases: []string{"release prep", "release"}, Color: map[string]interface{}{"background": "#dbeafe", "badge": "release"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "release_prep", "phase": "release_prep"}},
			{PhaseKey: "deployed", Title: "Deployed", Aliases: []string{"deployed", "deploy"}, Color: map[string]interface{}{"background": "#fde68a", "badge": "deploy"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "deployed", "phase": "deployed"}},
			{PhaseKey: "observe", Title: "Observe", Aliases: []string{"observe", "post release", "stabilize"}, Color: map[string]interface{}{"background": "#e9d5ff", "badge": "observe"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "observe", "phase": "observe"}},
			{PhaseKey: "done", Title: "Done", Aliases: []string{"done", "ready"}, Color: map[string]interface{}{"background": "#dcfce7", "badge": "done"}, Status: map[string]interface{}{"workflow": dwhWorkflowProfile, "dwh_phase": "done", "phase": "done", "is_done": true}},
		},
	},
}

func NewDWHUseCase(
	projectRepo ports.ProjectRepository,
	boardRepo ports.BoardRepository,
	columnRepo ports.ColumnRepository,
	featureStore ports.ProjectFeatureStore,
	boardUC *BoardUseCase,
	columnUC *ColumnUseCase,
) *DWHUseCase {
	if projectRepo == nil || boardRepo == nil || columnRepo == nil || boardUC == nil || columnUC == nil {
		return nil
	}
	return &DWHUseCase{
		projectRepo:  projectRepo,
		boardRepo:    boardRepo,
		columnRepo:   columnRepo,
		featureStore: featureStore,
		boardUC:      boardUC,
		columnUC:     columnUC,
	}
}

func (uc *DWHUseCase) GetInsights(ctx context.Context, projectID uuid.UUID, userID uuid.UUID) (*DWHProjectInsights, error) {
	if uc == nil || projectID == uuid.Nil || userID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}
	snapshot, err := uc.inspectProject(ctx, projectID, userID)
	if err != nil {
		return nil, err
	}
	return &DWHProjectInsights{
		ProjectID:             projectID,
		Detected:              snapshot.Detected,
		DetectionScore:        snapshot.DetectionScore,
		DetectionSignals:      append([]string(nil), snapshot.DetectionSignals...),
		ArchitectureLayers:    append([]string(nil), snapshot.ArchitectureLayers...),
		DerivedSignals:        append([]string(nil), snapshot.DerivedSignals...),
		ProjectState:          snapshot.ProjectState,
		ProjectStatusKeys:     append([]string(nil), snapshot.ProjectStatusKeys...),
		BoardCount:            snapshot.BoardCount,
		TaskCount:             snapshot.TaskCount,
		OpenTaskCount:         snapshot.OpenTaskCount,
		DoneTaskCount:         snapshot.DoneTaskCount,
		MemberCount:           snapshot.MemberCount,
		WorkflowCoverage:      snapshot.WorkflowCoverage,
		MissingWorkflowStages: append([]string(nil), snapshot.MissingWorkflow...),
		Stages:                buildDWHStageResponses(snapshot.Stages),
		QualityHints:          cloneDWHQualityHints(snapshot.QualityHints),
	}, nil
}

func (uc *DWHUseCase) ListQualityHints(ctx context.Context, projectID uuid.UUID, userID uuid.UUID) ([]*DWHQualityHint, error) {
	if uc == nil || projectID == uuid.Nil || userID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}
	snapshot, err := uc.inspectProject(ctx, projectID, userID)
	if err != nil {
		return nil, err
	}
	return cloneDWHQualityHints(snapshot.QualityHints), nil
}

func (uc *DWHUseCase) BootstrapWorkflow(ctx context.Context, input DWHBootstrapInput) (*DWHBootstrapResult, error) {
	if uc == nil || input.ProjectID == uuid.Nil || input.UserID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}
	snapshot, err := uc.inspectProject(ctx, input.ProjectID, input.UserID)
	if err != nil {
		return nil, err
	}
	if !snapshot.Detected && !input.Force {
		return nil, domain.ErrDWHBootstrapNotAllowed
	}

	stageByKey := make(map[string]*dwhStageAssessment, len(snapshot.Stages))
	for _, stage := range snapshot.Stages {
		if stage == nil {
			continue
		}
		stageByKey[stage.Blueprint.StageKey] = stage
	}

	result := &DWHBootstrapResult{
		ProjectID:        input.ProjectID,
		Detected:         snapshot.Detected,
		Forced:           input.Force,
		DetectionSignals: append([]string(nil), snapshot.DetectionSignals...),
	}

	for _, blueprint := range dwhWorkflowBlueprints {
		stage := stageByKey[blueprint.StageKey]
		if stage == nil {
			stage = &dwhStageAssessment{Blueprint: blueprint}
			stageByKey[blueprint.StageKey] = stage
		}

		board := stage.Board
		if board == nil {
			comment := blueprint.Description
			createdBoard, err := uc.boardUC.CreateBoard(ctx, CreateBoardInput{
				ProjectID: input.ProjectID,
				UserID:    input.UserID,
				Title:     blueprint.Title,
				Comment:   &comment,
				Status:    cloneJSONMap(blueprint.Status),
			})
			if err != nil {
				return nil, err
			}
			board = createdBoard
			stage.Board = board
			result.CreatedBoards = append(result.CreatedBoards, createdBoard)
		} else {
			result.ReusedBoards = append(result.ReusedBoards, &DWHBootstrapBoard{
				StageKey:   blueprint.StageKey,
				BoardID:    board.ID,
				BoardTitle: board.Title,
			})
			if updated, err := uc.ensureBoardWorkflowMetadata(ctx, input.ProjectID, input.UserID, board, blueprint); err != nil {
				return nil, err
			} else if updated {
				result.UpdatedBoardIDs = append(result.UpdatedBoardIDs, board.ID)
			}
		}

		columns, err := uc.columnRepo.ListColumnsByBoard(ctx, board.ID, input.ProjectID, input.UserID, defaultColumnGroupKey)
		if err != nil {
			return nil, err
		}
		stage.Columns = columns

		phaseColumns := matchDWHColumns(columns, blueprint)
		for _, columnBlueprint := range blueprint.Columns {
			column := phaseColumns[columnBlueprint.PhaseKey]
			if column == nil {
				title := columnBlueprint.Title
				createdColumn, err := uc.columnUC.CreateColumn(ctx, CreateColumnInput{
					ProjectID: input.ProjectID,
					BoardID:   board.ID,
					UserID:    input.UserID,
					Title:     &title,
					Color:     cloneJSONMap(columnBlueprint.Color),
					Status:    cloneJSONMap(columnBlueprint.Status),
				})
				if err != nil {
					return nil, err
				}
				stage.Columns = append(stage.Columns, createdColumn)
				result.CreatedColumns = append(result.CreatedColumns, createdColumn)
				continue
			}
			if updated, err := uc.ensureColumnWorkflowMetadata(ctx, input.ProjectID, board.ID, input.UserID, column, columnBlueprint); err != nil {
				return nil, err
			} else if updated {
				result.UpdatedColumnIDs = append(result.UpdatedColumnIDs, column.ID)
			}
		}
	}

	projectStatus := cloneJSONMap(snapshot.Project.Status)
	if projectStatus == nil {
		projectStatus = make(map[string]interface{})
	}
	projectStatus["domain_profile"] = dwhDomainProfile
	projectStatus["workflow_profile"] = dwhWorkflowProfile
	projectStatus["workflow_bootstrap_version"] = dwhBootstrapVersion
	projectStatus["workflow_bootstrapped_at"] = time.Now().UTC().Format(time.RFC3339)
	if validatedStatus, err := validateStatus(projectStatus); err == nil {
		if err := uc.projectRepo.Update(ctx, &domain.ProjectUpdate{
			ID:     input.ProjectID,
			UserID: input.UserID,
			Status: &validatedStatus,
		}); err == nil {
			result.ProjectStatusApplied = true
			result.ProjectStatus = validatedStatus
		} else if !errors.Is(err, domain.ErrNotFound) && !errors.Is(err, domain.ErrForbidden) {
			return nil, err
		}
	} else {
		return nil, err
	}

	syncProjectFeatures(ctx, uc.featureStore, input.ProjectID)
	sortUUIDs(result.UpdatedBoardIDs)
	sortUUIDs(result.UpdatedColumnIDs)
	return result, nil
}

func (uc *DWHUseCase) inspectProject(ctx context.Context, projectID uuid.UUID, userID uuid.UUID) (*dwhProjectSnapshot, error) {
	project, err := uc.projectRepo.GetByID(ctx, projectID, userID)
	if err != nil {
		return nil, err
	}
	features, err := loadProjectFeatureMap(ctx, uc.featureStore, projectID)
	if err != nil {
		return nil, err
	}
	boards, err := uc.boardRepo.ListBoardsByProject(ctx, projectID, userID)
	if err != nil {
		return nil, err
	}

	stageStates, explicitBoardStageCount, err := uc.assessDWHWorkflow(ctx, projectID, userID, boards)
	if err != nil {
		return nil, err
	}

	architectureLayers := extractStringListSignal(features[domain.ProjectFeatureArchitectureLayers])
	derivedSignals := extractStringListSignal(features[domain.ProjectFeatureDerivedDomainSignals])
	projectStatusKeys := extractStringListSignal(features[domain.ProjectFeatureProjectStatusKeys])
	projectState := extractOptionalStringFeature(features[domain.ProjectFeatureProjectState])
	if projectState == "" && project != nil && project.Status != nil {
		projectState = extractOptionalString(project.Status["state"])
	}

	detectionSignals := make(map[string]struct{})
	score := 0
	if containsStringSignal(architectureLayers, dwhDomainProfile) {
		detectionSignals["architecture:dwh"] = struct{}{}
		score += 70
	}
	if containsStringSignal(derivedSignals, dwhDomainProfile) {
		detectionSignals["derived:dwh"] = struct{}{}
		score += 35
	}
	if containsStringSignal(architectureLayers, "analytics") || containsStringSignal(derivedSignals, "analytics") {
		detectionSignals["derived:analytics"] = struct{}{}
		score += 10
	}
	if project != nil && project.Status != nil {
		if normalizeArchitectureSignal(extractOptionalString(project.Status["domain_profile"])) == dwhDomainProfile {
			detectionSignals["project_status:domain_profile"] = struct{}{}
			score += 50
		}
		if normalizeArchitectureSignal(extractOptionalString(project.Status["workflow_profile"])) == dwhWorkflowProfile {
			detectionSignals["project_status:workflow_profile"] = struct{}{}
			score += 25
		}
	}
	if explicitBoardStageCount > 0 {
		detectionSignals["workflow:dwh"] = struct{}{}
		score += 20
	}
	if score > 100 {
		score = 100
	}
	detected := score >= 35
	missingStages := make([]string, 0, len(stageStates))
	presentStages := 0
	for _, stage := range stageStates {
		if stage == nil {
			continue
		}
		if stage.Board == nil {
			missingStages = append(missingStages, stage.Blueprint.StageKey)
			continue
		}
		presentStages++
	}
	coverage := 0
	if len(dwhWorkflowBlueprints) > 0 {
		coverage = presentStages * 100 / len(dwhWorkflowBlueprints)
	}

	boardCount := extractIntFeature(features[domain.ProjectFeatureBoardCount])
	taskCount := extractIntFeature(features[domain.ProjectFeatureTaskCount])
	openTaskCount := extractIntFeature(features[domain.ProjectFeatureOpenTaskCount])
	doneTaskCount := extractIntFeature(features[domain.ProjectFeatureDoneTaskCount])
	memberCount := extractIntFeature(features[domain.ProjectFeatureMemberCount])

	hints := buildDWHQualityHints(project, detected, architectureLayers, derivedSignals, projectState, openTaskCount, doneTaskCount, memberCount, stageStates, missingStages)
	if len(hints) > maxDWHQualityHints {
		hints = hints[:maxDWHQualityHints]
	}

	return &dwhProjectSnapshot{
		Project:            project,
		Features:           features,
		Detected:           detected,
		DetectionScore:     score,
		DetectionSignals:   sortedSignalList(detectionSignals),
		ArchitectureLayers: architectureLayers,
		DerivedSignals:     derivedSignals,
		ProjectState:       projectState,
		ProjectStatusKeys:  projectStatusKeys,
		BoardCount:         boardCount,
		TaskCount:          taskCount,
		OpenTaskCount:      openTaskCount,
		DoneTaskCount:      doneTaskCount,
		MemberCount:        memberCount,
		Stages:             stageStates,
		MissingWorkflow:    missingStages,
		WorkflowCoverage:   coverage,
		QualityHints:       hints,
	}, nil
}

func (uc *DWHUseCase) assessDWHWorkflow(ctx context.Context, projectID uuid.UUID, userID uuid.UUID, boards []*domain.Board) ([]*dwhStageAssessment, int, error) {
	stageStates := make([]*dwhStageAssessment, 0, len(dwhWorkflowBlueprints))
	assignedBoards := make(map[uuid.UUID]string)
	explicitAssignments := 0
	for _, blueprint := range dwhWorkflowBlueprints {
		stageStates = append(stageStates, &dwhStageAssessment{Blueprint: blueprint})
	}

	for _, board := range boards {
		if board == nil {
			continue
		}
		stageKey, explicit := detectDWHBoardStage(board)
		if stageKey == "" {
			continue
		}
		index := findDWHBlueprintIndex(stageKey)
		if index < 0 || stageStates[index].Board != nil {
			continue
		}
		stageStates[index].Board = board
		assignedBoards[board.ID] = stageKey
		if explicit {
			explicitAssignments++
		}
	}

	for _, board := range boards {
		if board == nil {
			continue
		}
		if _, exists := assignedBoards[board.ID]; exists {
			continue
		}
		stageKey := detectDWHBoardStageByTitle(board)
		if stageKey == "" {
			continue
		}
		index := findDWHBlueprintIndex(stageKey)
		if index < 0 || stageStates[index].Board != nil {
			continue
		}
		stageStates[index].Board = board
		assignedBoards[board.ID] = stageKey
	}

	for _, stage := range stageStates {
		if stage == nil || stage.Board == nil {
			continue
		}
		columns, err := uc.columnRepo.ListColumnsByBoard(ctx, stage.Board.ID, projectID, userID, defaultColumnGroupKey)
		if err != nil {
			return nil, 0, err
		}
		stage.Columns = columns
		stage.MissingColumns = findMissingDWHColumns(columns, stage.Blueprint)
	}
	return stageStates, explicitAssignments, nil
}

func (uc *DWHUseCase) ensureBoardWorkflowMetadata(ctx context.Context, projectID uuid.UUID, userID uuid.UUID, board *domain.Board, blueprint dwhBoardBlueprint) (bool, error) {
	if board == nil {
		return false, nil
	}
	target := cloneJSONMap(board.Status)
	for key, value := range blueprint.Status {
		target[key] = value
	}
	validated, err := validateStatus(target)
	if err != nil {
		return false, err
	}
	if reflect.DeepEqual(board.Status, validated) {
		return false, nil
	}
	if err := uc.boardRepo.UpdateBoard(ctx, &domain.BoardUpdate{
		ID:        board.ID,
		ProjectID: projectID,
		UserID:    userID,
		Status:    &validated,
	}); err != nil {
		return false, err
	}
	board.Status = validated
	return true, nil
}

func (uc *DWHUseCase) ensureColumnWorkflowMetadata(ctx context.Context, projectID uuid.UUID, boardID uuid.UUID, userID uuid.UUID, column *domain.Column, blueprint dwhColumnBlueprint) (bool, error) {
	if column == nil {
		return false, nil
	}
	target := cloneJSONMap(column.Status)
	for key, value := range blueprint.Status {
		target[key] = value
	}
	validated, err := validateColumnStatus(target)
	if err != nil {
		return false, err
	}
	if reflect.DeepEqual(column.Status, validated) {
		return false, nil
	}
	if err := uc.columnRepo.UpdateColumn(ctx, &domain.ColumnUpdate{
		ID:        column.ID,
		BoardID:   boardID,
		ProjectID: projectID,
		UserID:    userID,
		Status:    &validated,
	}); err != nil {
		return false, err
	}
	column.Status = validated
	return true, nil
}

func buildDWHStageResponses(stages []*dwhStageAssessment) []*DWHWorkflowStage {
	if len(stages) == 0 {
		return nil
	}
	resp := make([]*DWHWorkflowStage, 0, len(stages))
	for _, stage := range stages {
		if stage == nil {
			continue
		}
		item := &DWHWorkflowStage{
			StageKey:       stage.Blueprint.StageKey,
			StageTitle:     stage.Blueprint.Title,
			Present:        stage.Board != nil,
			MissingColumns: append([]string(nil), stage.MissingColumns...),
		}
		if stage.Board != nil {
			item.BoardID = &stage.Board.ID
			item.BoardTitle = stage.Board.Title
			item.Columns = make([]string, 0, len(stage.Columns))
			for _, column := range stage.Columns {
				if column == nil {
					continue
				}
				item.Columns = append(item.Columns, column.Title)
			}
		}
		resp = append(resp, item)
	}
	return resp
}

func buildDWHQualityHints(
	project *domain.Project,
	detected bool,
	architectureLayers []string,
	derivedSignals []string,
	projectState string,
	openTaskCount int,
	doneTaskCount int,
	memberCount int,
	stages []*dwhStageAssessment,
	missingStages []string,
) []*DWHQualityHint {
	hints := make([]*DWHQualityHint, 0, 8)
	if !detected {
		hints = append(hints, &DWHQualityHint{
			Code:            "dwh_profile_weak",
			Severity:        "warning",
			Title:           "DWH profile is not confirmed",
			Description:     "Project does not yet have enough explicit DWH signals in architecture or derived features.",
			SuggestedAction: "Add architecture entries for DWH-related tasks or run bootstrap with force=true if this project is intentionally warehouse-oriented.",
		})
	}
	if len(missingStages) > 0 {
		severity := "warning"
		for _, stageKey := range missingStages {
			if stageKey == "quality_observability" {
				severity = "high"
				break
			}
		}
		hints = append(hints, &DWHQualityHint{
			Code:            "dwh_workflow_incomplete",
			Severity:        severity,
			Title:           "DWH workflow boards are incomplete",
			Description:     "The project does not yet cover all core DWH workflow stages.",
			SuggestedAction: "Run DWH bootstrap or add the missing boards manually so the pipeline covers sources, ingestion, transformations, quality and release stages.",
			MissingItems:    append([]string(nil), missingStages...),
		})
	}
	for _, stage := range stages {
		if stage == nil || len(stage.MissingColumns) == 0 {
			continue
		}
		hints = append(hints, &DWHQualityHint{
			Code:            "dwh_stage_columns_incomplete",
			Severity:        "warning",
			Title:           "DWH stage is missing workflow columns",
			Description:     "One of the DWH workflow stages exists, but its execution columns are incomplete.",
			SuggestedAction: "Add the missing columns or rerun DWH bootstrap to restore the stage workflow.",
			RelatedStage:    stage.Blueprint.StageKey,
			MissingItems:    append([]string(nil), stage.MissingColumns...),
		})
	}
	if detected && containsStringSignal(derivedSignals, dwhDomainProfile) && !containsStringSignal(architectureLayers, dwhDomainProfile) {
		hints = append(hints, &DWHQualityHint{
			Code:            "dwh_architecture_unconfirmed",
			Severity:        "info",
			Title:           "DWH is inferred but not explicit in architecture",
			Description:     "The service sees DWH traits in derived signals, but there is no explicit DWH architecture layer captured yet.",
			SuggestedAction: "Add architecture entries tagged with the DWH layer so recommendations and later quality checks rely on explicit architecture data.",
		})
	}
	if normalizeArchitectureSignal(projectState) == "closed" && openTaskCount > 0 {
		hints = append(hints, &DWHQualityHint{
			Code:            "closed_project_has_open_tasks",
			Severity:        "high",
			Title:           "Closed DWH project still has open tasks",
			Description:     "Project state is closed, but there are still open tasks in the workflow.",
			SuggestedAction: "Either reopen the project or close the remaining tasks so delivery state and workflow state stop drifting apart.",
		})
	}
	if detected && memberCount > 0 && memberCount < 2 {
		hints = append(hints, &DWHQualityHint{
			Code:            "dwh_low_bus_factor",
			Severity:        "info",
			Title:           "DWH workflow has a low bus factor",
			Description:     "Only one active member is visible in the project while DWH delivery usually spans ingestion, modeling and observability responsibilities.",
			SuggestedAction: "Review staffing or shared ownership to reduce delivery and support risk.",
		})
	}
	if detected && openTaskCount > 0 && doneTaskCount == 0 {
		hints = append(hints, &DWHQualityHint{
			Code:            "dwh_no_completed_work",
			Severity:        "warning",
			Title:           "DWH workflow has no completed tasks yet",
			Description:     "The project has active work but nothing completed, which can indicate an unbootstrapped or blocked delivery flow.",
			SuggestedAction: "Bootstrap the workflow or review whether tasks are being moved across DWH stages consistently.",
		})
	}
	if project != nil && project.Status != nil {
		if normalizeArchitectureSignal(extractOptionalString(project.Status["workflow_profile"])) == dwhWorkflowProfile && len(missingStages) == 0 {
			hints = append(hints, &DWHQualityHint{
				Code:        "dwh_workflow_ready",
				Severity:    "info",
				Title:       "DWH workflow is structurally ready",
				Description: "The project already has the core DWH stages in place and can be used as a base for quality checks and delivery analytics.",
			})
		}
	}
	return hints
}

func loadProjectFeatureMap(ctx context.Context, store ports.ProjectFeatureStore, projectID uuid.UUID) (map[string]interface{}, error) {
	if store == nil || projectID == uuid.Nil {
		return map[string]interface{}{}, nil
	}
	features, err := store.ListProjectFeatures(ctx, projectID)
	if err != nil {
		return nil, err
	}
	if len(features) == 0 {
		_ = store.RefreshProjectFeatures(ctx, projectID)
		features, err = store.ListProjectFeatures(ctx, projectID)
		if err != nil {
			return nil, err
		}
	}
	if features == nil {
		return map[string]interface{}{}, nil
	}
	return features, nil
}

func detectDWHBoardStage(board *domain.Board) (string, bool) {
	if board == nil || board.Status == nil {
		return "", false
	}
	stageKey := normalizeArchitectureSignal(extractOptionalString(board.Status["dwh_stage"]))
	if findDWHBlueprintIndex(stageKey) >= 0 {
		return stageKey, true
	}
	return "", false
}

func detectDWHBoardStageByTitle(board *domain.Board) string {
	if board == nil {
		return ""
	}
	if board.Status != nil {
		boardType := normalizeArchitectureSignal(extractOptionalString(board.Status["type"]))
		if boardType != "" && boardType != defaultBoardType {
			return ""
		}
	}
	title := normalizeDWHText(board.Title)
	if title == "" {
		return ""
	}
	for _, blueprint := range dwhWorkflowBlueprints {
		for _, alias := range append([]string{blueprint.Title}, blueprint.Aliases...) {
			if normalizedAlias := normalizeDWHText(alias); normalizedAlias != "" && strings.Contains(title, normalizedAlias) {
				return blueprint.StageKey
			}
		}
	}
	return ""
}

func findDWHBlueprintIndex(stageKey string) int {
	for i, blueprint := range dwhWorkflowBlueprints {
		if blueprint.StageKey == stageKey {
			return i
		}
	}
	return -1
}

func findMissingDWHColumns(columns []*domain.Column, blueprint dwhBoardBlueprint) []string {
	matched := matchDWHColumns(columns, blueprint)
	missing := make([]string, 0, len(blueprint.Columns))
	for _, columnBlueprint := range blueprint.Columns {
		if matched[columnBlueprint.PhaseKey] == nil {
			missing = append(missing, columnBlueprint.Title)
		}
	}
	return missing
}

func matchDWHColumns(columns []*domain.Column, blueprint dwhBoardBlueprint) map[string]*domain.Column {
	matched := make(map[string]*domain.Column, len(blueprint.Columns))
	assigned := make(map[uuid.UUID]struct{})
	for _, column := range columns {
		if column == nil || column.Status == nil {
			continue
		}
		phase := normalizeArchitectureSignal(extractOptionalString(column.Status["dwh_phase"]))
		if phase == "" {
			continue
		}
		for _, columnBlueprint := range blueprint.Columns {
			if columnBlueprint.PhaseKey == phase && matched[columnBlueprint.PhaseKey] == nil {
				matched[columnBlueprint.PhaseKey] = column
				assigned[column.ID] = struct{}{}
				break
			}
		}
	}
	for _, column := range columns {
		if column == nil {
			continue
		}
		if _, exists := assigned[column.ID]; exists {
			continue
		}
		title := normalizeDWHText(column.Title)
		if title == "" {
			continue
		}
		for _, columnBlueprint := range blueprint.Columns {
			if matched[columnBlueprint.PhaseKey] != nil {
				continue
			}
			for _, alias := range append([]string{columnBlueprint.Title}, columnBlueprint.Aliases...) {
				if normalizedAlias := normalizeDWHText(alias); normalizedAlias != "" && strings.Contains(title, normalizedAlias) {
					matched[columnBlueprint.PhaseKey] = column
					assigned[column.ID] = struct{}{}
					break
				}
			}
		}
	}
	return matched
}

func containsStringSignal(values []string, target string) bool {
	normalizedTarget := normalizeArchitectureSignal(target)
	for _, value := range values {
		if normalizeArchitectureSignal(value) == normalizedTarget {
			return true
		}
	}
	return false
}

func extractIntFeature(raw interface{}) int {
	switch value := raw.(type) {
	case int:
		return value
	case int64:
		return int(value)
	case float64:
		return int(value)
	default:
		return 0
	}
}

func extractOptionalStringFeature(raw interface{}) string {
	if value, ok := raw.(string); ok {
		return strings.TrimSpace(value)
	}
	return ""
}

func extractOptionalString(raw interface{}) string {
	value, ok := raw.(string)
	if !ok {
		return ""
	}
	return strings.TrimSpace(value)
}

func normalizeDWHText(value string) string {
	replacer := strings.NewReplacer("&", " and ", "-", " ", "_", " ", "/", " ", "\\", " ", ",", " ", "(", " ", ")", " ", ":", " ")
	return strings.Join(strings.Fields(strings.ToLower(replacer.Replace(strings.TrimSpace(value)))), " ")
}

func cloneJSONMap(source map[string]interface{}) map[string]interface{} {
	if source == nil {
		return nil
	}
	cloned := make(map[string]interface{}, len(source))
	for key, value := range source {
		cloned[key] = value
	}
	return cloned
}

func cloneDWHQualityHints(source []*DWHQualityHint) []*DWHQualityHint {
	if len(source) == 0 {
		return nil
	}
	cloned := make([]*DWHQualityHint, 0, len(source))
	for _, hint := range source {
		if hint == nil {
			continue
		}
		copyHint := *hint
		copyHint.MissingItems = append([]string(nil), hint.MissingItems...)
		cloned = append(cloned, &copyHint)
	}
	return cloned
}

func sortUUIDs(values []uuid.UUID) {
	sort.Slice(values, func(i, j int) bool {
		return values[i].String() < values[j].String()
	})
}
