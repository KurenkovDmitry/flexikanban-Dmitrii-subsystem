package app

import (
	"encoding/json"
	"net/url"
	"regexp"
	"strings"
	"unicode/utf8"

	"project-service-main/internal/domain"
)

const (
	MaxProjectsPerUser           = 10
	MaxFilesPerProject           = 50
	MaxFileSizeBytes             = 20 << 20
	MaxUploadRequestBytes        = MaxFileSizeBytes + (1 << 20)
	MaxZipEntries                = 200
	MaxZipTotalUncompressedBytes = 200 << 20
	MaxZipCompressionRatio       = 20
	maxTitleLen                  = 120
	maxCommentLen                = 2000
	maxTaskReminderFrequencyLen  = 64
	maxBoardStyleBytes           = 8192
	maxProjectStatusBytes        = 8192
	maxFileURLLen                = 2048
	maxFileTypeLen               = 128
	maxRoleNameLen               = 64
	maxRolesPerEntity            = 50
)

var htmlTagPattern = regexp.MustCompile(`(?i)<\s*/?\s*[a-z][^>]*>`)

func validateRequiredText(value string, maxLen int) (string, error) {
	trimmed := strings.TrimSpace(value)
	if trimmed == "" {
		return "", domain.ErrInvalidInput
	}
	if utf8.RuneCountInString(trimmed) > maxLen {
		return "", domain.ErrInvalidInput
	}
	if containsInvalidControl(trimmed) || htmlTagPattern.MatchString(trimmed) {
		return "", domain.ErrInvalidInput
	}
	return trimmed, nil
}

func validateOptionalText(value *string, maxLen int) (*string, error) {
	if value == nil {
		return nil, nil
	}
	trimmed := strings.TrimSpace(*value)
	if utf8.RuneCountInString(trimmed) > maxLen {
		return nil, domain.ErrInvalidInput
	}
	if containsInvalidControl(trimmed) || htmlTagPattern.MatchString(trimmed) {
		return nil, domain.ErrInvalidInput
	}
	return &trimmed, nil
}

func validateBoardStyle(style map[string]interface{}) (map[string]interface{}, error) {
	if style == nil {
		return nil, nil
	}
	payload, err := json.Marshal(style)
	if err != nil {
		return nil, domain.ErrInvalidInput
	}
	if len(payload) > maxBoardStyleBytes {
		return nil, domain.ErrInvalidInput
	}
	return style, nil
}

func validateStatusMap(status map[string]interface{}) (map[string]interface{}, error) {
	if status == nil {
		return nil, nil
	}
	payload, err := json.Marshal(status)
	if err != nil {
		return nil, domain.ErrInvalidInput
	}
	if len(payload) > maxProjectStatusBytes {
		return nil, domain.ErrInvalidInput
	}
	return status, nil
}

func validateURL(value string, maxLen int) (string, error) {
	trimmed := strings.TrimSpace(value)
	if trimmed == "" {
		return "", domain.ErrInvalidInput
	}
	if utf8.RuneCountInString(trimmed) > maxLen {
		return "", domain.ErrInvalidInput
	}
	if containsInvalidControl(trimmed) {
		return "", domain.ErrInvalidInput
	}
	parsed, err := url.ParseRequestURI(trimmed)
	if err != nil || parsed.Scheme == "" || parsed.Host == "" {
		return "", domain.ErrInvalidInput
	}
	return trimmed, nil
}

func containsInvalidControl(value string) bool {
	for _, r := range value {
		if r < 32 && r != '\n' && r != '\r' && r != '\t' {
			return true
		}
	}
	return false
}

func validateRoleList(roles []string) ([]string, error) {
	if roles == nil {
		return nil, nil
	}
	if len(roles) == 0 {
		return []string{}, nil
	}
	normalized := make([]string, 0, len(roles))
	seen := make(map[string]struct{}, len(roles))
	for _, role := range roles {
		trimmed := strings.TrimSpace(role)
		if trimmed == "" {
			return nil, domain.ErrInvalidInput
		}
		if utf8.RuneCountInString(trimmed) > maxRoleNameLen {
			return nil, domain.ErrInvalidInput
		}
		if containsInvalidControl(trimmed) || htmlTagPattern.MatchString(trimmed) {
			return nil, domain.ErrInvalidInput
		}
		if _, ok := seen[trimmed]; ok {
			continue
		}
		seen[trimmed] = struct{}{}
		normalized = append(normalized, trimmed)
	}
	if len(normalized) > maxRolesPerEntity {
		return nil, domain.ErrInvalidInput
	}
	return normalized, nil
}
