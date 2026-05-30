package app

import (
	"context"
	"strings"

	"github.com/google/uuid"
	"project-service-main/internal/ports"
)

const (
	templateProjectArchitectureLayersKey      = "project_architecture_layers"
	templateProjectArchitectureSourceTypesKey = "project_architecture_source_types"
	templateBoardTypeKey                      = "board_type"
)

func loadProjectTemplateFeatureSignals(ctx context.Context, store ports.ProjectFeatureStore, projectID uuid.UUID) (architectureTemplateSignals, error) {
	if store == nil || projectID == uuid.Nil {
		return architectureTemplateSignals{}, nil
	}

	features, err := store.ListProjectFeatures(ctx, projectID)
	if err != nil {
		return architectureTemplateSignals{}, err
	}
	if len(features) == 0 {
		_ = store.RefreshProjectFeatures(ctx, projectID)
		features, err = store.ListProjectFeatures(ctx, projectID)
		if err != nil {
			return architectureTemplateSignals{}, err
		}
	}
	return collectFeatureStoreSignals(features), nil
}

func extractNormalizedString(raw any) string {
	value, ok := raw.(string)
	if !ok {
		return ""
	}
	return normalizeArchitectureSignal(value)
}

func extractNormalizedMapKeys(raw any) []string {
	if raw == nil {
		return nil
	}
	set := make(map[string]struct{})
	var walk func(any)
	walk = func(value any) {
		switch v := value.(type) {
		case map[string]interface{}:
			for key, nested := range v {
				normalized := normalizeArchitectureSignal(key)
				if normalized != "" {
					set[normalized] = struct{}{}
				}
				walk(nested)
			}
		case []interface{}:
			for _, nested := range v {
				walk(nested)
			}
		}
	}
	walk(raw)
	return sortedSignalList(set)
}

func buildTextSignalList(values ...string) []string {
	set := make(map[string]struct{})
	for _, value := range values {
		for _, token := range splitTokens(normalizeSearchText(value)) {
			if len(strings.TrimSpace(token)) < 2 {
				continue
			}
			set[token] = struct{}{}
		}
	}
	return sortedSignalList(set)
}

func weightedSignalScore(current []string, template []string, weight int) int {
	if weight <= 0 || len(current) == 0 || len(template) == 0 {
		return 0
	}
	return jaccardScore(current, template) * weight / 100
}
