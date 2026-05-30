package app

import (
	"context"
	"sort"
	"strings"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
)

const maxRecommendedProjectTemplates = 100

type RecommendedProjectTemplate struct {
	Template                   *domain.ProjectTemplate `json:"template"`
	Score                      int                     `json:"score"`
	MatchedArchitectureLayers  []string                `json:"matched_architecture_layers,omitempty"`
	ProjectArchitectureLayers  []string                `json:"project_architecture_layers,omitempty"`
	TemplateArchitectureLayers []string                `json:"template_architecture_layers,omitempty"`
}

type architectureTemplateSignals struct {
	Layers      []string
	SourceTypes []string
}

type projectTemplateSignals struct {
	Layers         []string
	SourceTypes    []string
	StatusKeys     []string
	BoardStyleKeys []string
	VisibleRoles   []string
	TextSignals    []string
}

func (uc *ProjectUseCase) ListRecommendedTemplates(ctx context.Context, projectID uuid.UUID, userID uuid.UUID, limit int) ([]*RecommendedProjectTemplate, error) {
	if projectID == uuid.Nil || userID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}
	if limit < 0 || limit > maxRecommendedProjectTemplates {
		return nil, domain.ErrInvalidInput
	}
	project, err := uc.repo.GetByID(ctx, projectID, userID)
	if err != nil {
		return nil, err
	}
	projectSignals, err := uc.loadProjectArchitectureSignals(ctx, projectID, userID)
	if err != nil {
		return nil, err
	}
	currentSignals := collectProjectSignals(buildProjectRecommendationStructure(project, projectSignals), project.Title, project.Comment)

	return uc.rankRecommendedProjectTemplates(ctx, userID, currentSignals, limit)
}

func (uc *ProjectUseCase) ListRecommendedTemplatesFromDraft(ctx context.Context, input RecommendProjectTemplatesInput) ([]*RecommendedProjectTemplate, error) {
	if input.UserID == uuid.Nil {
		return nil, domain.ErrInvalidInput
	}
	if input.Limit < 0 || input.Limit > maxRecommendedProjectTemplates {
		return nil, domain.ErrInvalidInput
	}

	title, err := validateOptionalText(input.Title, maxTitleLen)
	if err != nil {
		return nil, err
	}
	comment, err := validateOptionalText(input.Comment, maxCommentLen)
	if err != nil {
		return nil, err
	}
	boardStyle, err := validateBoardStyle(input.BoardStyle)
	if err != nil {
		return nil, err
	}
	status, err := validateStatusMap(input.Status)
	if err != nil {
		return nil, err
	}
	visibleRoles, err := validateRoleList(input.VisibleForRoles)
	if err != nil {
		return nil, err
	}
	taskReminderFrequency, err := validateOptionalText(input.TaskReminderFrequency, maxTaskReminderFrequencyLen)
	if err != nil {
		return nil, err
	}

	draftSignals := architectureTemplateSignals{
		Layers:      normalizeSignalInputList(input.ArchitectureLayers),
		SourceTypes: normalizeSignalInputList(input.ArchitectureSourceTypes),
	}
	titleText := ""
	if title != nil {
		titleText = *title
	}
	currentSignals := collectProjectSignals(
		buildProjectDraftRecommendationStructure(boardStyle, status, visibleRoles, taskReminderFrequency, draftSignals),
		titleText,
		comment,
	)

	return uc.rankRecommendedProjectTemplates(ctx, input.UserID, currentSignals, input.Limit)
}

func (uc *ProjectUseCase) rankRecommendedProjectTemplates(ctx context.Context, userID uuid.UUID, currentSignals projectTemplateSignals, limit int) ([]*RecommendedProjectTemplate, error) {
	templates, err := uc.repo.ListTemplates(ctx, userID)
	if err != nil {
		return nil, err
	}

	recommended := make([]*RecommendedProjectTemplate, 0, len(templates))
	for _, template := range templates {
		templateSignals := collectProjectTemplateSignals(template)
		score, matched := calculateProjectTemplateScore(currentSignals, templateSignals)
		recommended = append(recommended, &RecommendedProjectTemplate{
			Template:                   template,
			Score:                      score,
			MatchedArchitectureLayers:  matched,
			ProjectArchitectureLayers:  append([]string(nil), currentSignals.Layers...),
			TemplateArchitectureLayers: append([]string(nil), templateSignals.Layers...),
		})
	}

	sort.SliceStable(recommended, func(i, j int) bool {
		if recommended[i].Score != recommended[j].Score {
			return recommended[i].Score > recommended[j].Score
		}
		if recommended[i].Template == nil || recommended[j].Template == nil {
			return recommended[j].Template == nil
		}
		return strings.ToLower(recommended[i].Template.Name) < strings.ToLower(recommended[j].Template.Name)
	})

	if limit > 0 && len(recommended) > limit {
		recommended = recommended[:limit]
	}
	return recommended, nil
}

func buildProjectRecommendationStructure(project *domain.Project, signals architectureTemplateSignals) map[string]interface{} {
	if project == nil {
		return nil
	}

	structure := map[string]interface{}{
		"board_style": project.BoardStyle,
		"status":      copyStatusWithoutOrder(project.Status),
	}
	if project.Comment != nil {
		structure["comment"] = *project.Comment
	}
	if len(project.VisibleForRoles) > 0 {
		structure["visible_for_roles"] = append([]string(nil), project.VisibleForRoles...)
	}
	if project.TaskReminderFrequency != nil {
		structure["task_reminder_frequency"] = *project.TaskReminderFrequency
	}
	if len(signals.Layers) > 0 {
		structure["architecture_layers"] = append([]string(nil), signals.Layers...)
	}
	if len(signals.SourceTypes) > 0 {
		structure["architecture_source_types"] = append([]string(nil), signals.SourceTypes...)
	}
	return structure
}

func buildProjectDraftRecommendationStructure(boardStyle map[string]interface{}, status map[string]interface{}, visibleRoles []string, taskReminderFrequency *string, signals architectureTemplateSignals) map[string]interface{} {
	structure := map[string]interface{}{
		"board_style": boardStyle,
		"status":      copyStatusWithoutOrder(status),
	}
	if len(visibleRoles) > 0 {
		structure["visible_for_roles"] = append([]string(nil), visibleRoles...)
	}
	if taskReminderFrequency != nil {
		structure["task_reminder_frequency"] = *taskReminderFrequency
	}
	if len(signals.Layers) > 0 {
		structure["architecture_layers"] = append([]string(nil), signals.Layers...)
	}
	if len(signals.SourceTypes) > 0 {
		structure["architecture_source_types"] = append([]string(nil), signals.SourceTypes...)
	}
	return structure
}

func (uc *ProjectUseCase) enrichTemplateStructureWithArchitecture(ctx context.Context, projectID uuid.UUID, userID uuid.UUID, structure map[string]interface{}) (map[string]interface{}, error) {
	signals, err := uc.loadProjectArchitectureSignals(ctx, projectID, userID)
	if err != nil {
		return nil, err
	}
	if len(signals.Layers) == 0 && len(signals.SourceTypes) == 0 {
		return structure, nil
	}
	if structure == nil {
		structure = make(map[string]interface{})
	}
	if len(signals.Layers) > 0 {
		structure["architecture_layers"] = append([]string(nil), signals.Layers...)
	}
	if len(signals.SourceTypes) > 0 {
		structure["architecture_source_types"] = append([]string(nil), signals.SourceTypes...)
	}
	return structure, nil
}

func (uc *ProjectUseCase) loadProjectArchitectureSignals(ctx context.Context, projectID uuid.UUID, userID uuid.UUID) (architectureTemplateSignals, error) {
	signals := architectureTemplateSignals{}

	if uc.architecture != nil {
		entries, err := uc.architecture.ListProjectEntries(ctx, projectID, userID, nil, nil, "")
		if err != nil {
			return architectureTemplateSignals{}, err
		}
		signals = mergeArchitectureTemplateSignals(signals, collectArchitectureTemplateSignals(entries))
	}

	if uc.featureStore != nil {
		features, err := uc.featureStore.ListProjectFeatures(ctx, projectID)
		if err != nil {
			return architectureTemplateSignals{}, err
		}
		if len(features) == 0 {
			_ = uc.featureStore.RefreshProjectFeatures(ctx, projectID)
			features, err = uc.featureStore.ListProjectFeatures(ctx, projectID)
			if err != nil {
				return architectureTemplateSignals{}, err
			}
		}
		signals = mergeArchitectureTemplateSignals(signals, collectFeatureStoreSignals(features))
	}

	return signals, nil
}

func collectArchitectureTemplateSignals(entries []*domain.ArchitectureEntry) architectureTemplateSignals {
	layerSet := make(map[string]struct{}, len(entries))
	sourceTypeSet := make(map[string]struct{}, len(entries))

	for _, entry := range entries {
		if entry == nil {
			continue
		}
		if entry.Layer != nil {
			layer := normalizeArchitectureSignal(entry.Layer.Title)
			if layer != "" {
				layerSet[layer] = struct{}{}
			}
		}
		sourceType := normalizeArchitectureSignal(entry.SourceType)
		if sourceType != "" {
			sourceTypeSet[sourceType] = struct{}{}
		}
	}

	return architectureTemplateSignals{
		Layers:      sortedSignalList(layerSet),
		SourceTypes: sortedSignalList(sourceTypeSet),
	}
}

func collectProjectTemplateSignals(template *domain.ProjectTemplate) projectTemplateSignals {
	if template == nil {
		return projectTemplateSignals{}
	}
	return collectProjectSignals(template.Structure, template.Name, template.Description)
}

func collectProjectSignals(structure map[string]interface{}, primaryText string, secondaryText *string) projectTemplateSignals {
	if structure == nil {
		structure = make(map[string]interface{})
	}

	comment := ""
	if secondaryText != nil {
		comment = *secondaryText
	} else if rawComment, ok := structure["comment"].(string); ok {
		comment = rawComment
	}
	title := primaryText
	if title == "" {
		if rawTitle, ok := structure["title"].(string); ok {
			title = rawTitle
		}
	}

	statusText := ""
	if statusMap, ok := structure["status"].(map[string]interface{}); ok {
		statusText = strings.Join([]string{
			extractOptionalString(statusMap["domain_profile"]),
			extractOptionalString(statusMap["workflow"]),
			extractOptionalString(statusMap["workflow_profile"]),
			extractOptionalString(statusMap["lifecycle"]),
			extractOptionalString(statusMap["state"]),
		}, " ")
	}

	return projectTemplateSignals{
		Layers:         extractStringListSignal(structure["architecture_layers"]),
		SourceTypes:    extractStringListSignal(structure["architecture_source_types"]),
		StatusKeys:     extractNormalizedMapKeys(structure["status"]),
		BoardStyleKeys: extractNormalizedMapKeys(structure["board_style"]),
		VisibleRoles:   extractStringListSignal(structure["visible_for_roles"]),
		TextSignals: buildTextSignalList(
			title,
			comment,
			extractOptionalString(structure["task_reminder_frequency"]),
			statusText,
		),
	}
}

func extractArchitectureTemplateSignals(structure map[string]interface{}) architectureTemplateSignals {
	if structure == nil {
		return architectureTemplateSignals{}
	}
	return architectureTemplateSignals{
		Layers:      extractStringListSignal(structure["architecture_layers"]),
		SourceTypes: extractStringListSignal(structure["architecture_source_types"]),
	}
}

func collectFeatureStoreSignals(features map[string]interface{}) architectureTemplateSignals {
	if len(features) == 0 {
		return architectureTemplateSignals{}
	}
	return architectureTemplateSignals{
		Layers: mergeSignalLists(
			extractStringListSignal(features[domain.ProjectFeatureArchitectureLayers]),
			extractStringListSignal(features[domain.ProjectFeatureDerivedDomainSignals]),
		),
		SourceTypes: extractStringListSignal(features[domain.ProjectFeatureArchitectureSourceTypes]),
	}
}

func mergeArchitectureTemplateSignals(base architectureTemplateSignals, extra architectureTemplateSignals) architectureTemplateSignals {
	return architectureTemplateSignals{
		Layers:      mergeSignalLists(base.Layers, extra.Layers),
		SourceTypes: mergeSignalLists(base.SourceTypes, extra.SourceTypes),
	}
}

func calculateProjectTemplateScore(current projectTemplateSignals, template projectTemplateSignals) (int, []string) {
	matchedLayers := intersectSignals(current.Layers, template.Layers)

	score := 0
	if len(matchedLayers) > 0 {
		score += 24
	}
	score += weightedSignalScore(current.SourceTypes, template.SourceTypes, 16)
	score += weightedSignalScore(current.StatusKeys, template.StatusKeys, 18)
	score += weightedSignalScore(current.BoardStyleKeys, template.BoardStyleKeys, 10)
	score += weightedSignalScore(current.VisibleRoles, template.VisibleRoles, 8)
	score += weightedSignalScore(current.TextSignals, template.TextSignals, 16)
	if score > 100 {
		score = 100
	}

	return score, matchedLayers
}

func mergeSignalLists(values ...[]string) []string {
	set := make(map[string]struct{})
	for _, items := range values {
		for _, item := range items {
			normalized := normalizeArchitectureSignal(item)
			if normalized != "" {
				set[normalized] = struct{}{}
			}
		}
	}
	return sortedSignalList(set)
}

func calculateArchitectureMatchScore(projectSignals architectureTemplateSignals, templateSignals architectureTemplateSignals) (int, []string) {
	matchedLayers := intersectSignals(projectSignals.Layers, templateSignals.Layers)
	layerScore := jaccardScore(projectSignals.Layers, templateSignals.Layers)
	sourceScore := jaccardScore(projectSignals.SourceTypes, templateSignals.SourceTypes)
	if layerScore == 0 {
		return sourceScore / 4, matchedLayers
	}
	score := layerScore + sourceScore/5
	if score > 100 {
		score = 100
	}
	return score, matchedLayers
}

func extractStringListSignal(raw any) []string {
	switch v := raw.(type) {
	case []string:
		set := make(map[string]struct{}, len(v))
		for _, item := range v {
			normalized := normalizeArchitectureSignal(item)
			if normalized != "" {
				set[normalized] = struct{}{}
			}
		}
		return sortedSignalList(set)
	case []interface{}:
		set := make(map[string]struct{}, len(v))
		for _, item := range v {
			str, ok := item.(string)
			if !ok {
				continue
			}
			normalized := normalizeArchitectureSignal(str)
			if normalized != "" {
				set[normalized] = struct{}{}
			}
		}
		return sortedSignalList(set)
	default:
		return nil
	}
}

func intersectSignals(left []string, right []string) []string {
	if len(left) == 0 || len(right) == 0 {
		return nil
	}
	rightSet := make(map[string]struct{}, len(right))
	for _, item := range right {
		rightSet[item] = struct{}{}
	}
	matched := make([]string, 0, len(left))
	for _, item := range left {
		if _, ok := rightSet[item]; ok {
			matched = append(matched, item)
		}
	}
	sort.Strings(matched)
	return matched
}

func jaccardScore(left []string, right []string) int {
	if len(left) == 0 || len(right) == 0 {
		return 0
	}
	unionSet := make(map[string]struct{}, len(left)+len(right))
	for _, item := range left {
		unionSet[item] = struct{}{}
	}
	intersection := 0
	for _, item := range right {
		if _, exists := unionSet[item]; exists {
			intersection++
		}
		unionSet[item] = struct{}{}
	}
	if len(unionSet) == 0 {
		return 0
	}
	return intersection * 100 / len(unionSet)
}

func sortedSignalList(set map[string]struct{}) []string {
	if len(set) == 0 {
		return nil
	}
	values := make([]string, 0, len(set))
	for item := range set {
		values = append(values, item)
	}
	sort.Strings(values)
	return values
}

func normalizeArchitectureSignal(value string) string {
	return strings.ToLower(strings.TrimSpace(value))
}

func normalizeSignalInputList(values []string) []string {
	if len(values) == 0 {
		return nil
	}
	set := make(map[string]struct{}, len(values))
	for _, value := range values {
		normalized := normalizeArchitectureSignal(value)
		if normalized == "" {
			continue
		}
		set[normalized] = struct{}{}
	}
	return sortedSignalList(set)
}
