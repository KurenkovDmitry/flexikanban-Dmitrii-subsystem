package http

import (
	"context"
	"encoding/json"
	"fmt"
	"net/http"
	"strings"
	"time"

	"github.com/google/uuid"
)

type UserAuthenticator interface {
	Authenticate(ctx context.Context, authorization string) (*AuthenticatedUser, error)
}

type AuthenticatedUser struct {
	UserID   uuid.UUID
	Email    string
	Roles    []string
	SafeMode bool
}

func (u *AuthenticatedUser) HasRole(role string) bool {
	if u == nil {
		return false
	}
	normalized := normalizeRoleName(role)
	if normalized == "" {
		return false
	}
	for _, item := range u.Roles {
		if normalizeRoleName(item) == normalized {
			return true
		}
	}
	return false
}

type UserAuthError struct {
	StatusCode int
	Message    string
}

func (e *UserAuthError) Error() string {
	if e == nil || strings.TrimSpace(e.Message) == "" {
		return "user authentication failed"
	}
	return strings.TrimSpace(e.Message)
}

type UserSSOAuthClient struct {
	baseURL    string
	httpClient *http.Client
}

func NewUserSSOAuthClient(baseURL string, timeout time.Duration) *UserSSOAuthClient {
	if timeout <= 0 {
		timeout = 5 * time.Second
	}
	return &UserSSOAuthClient{
		baseURL: strings.TrimSpace(baseURL),
		httpClient: &http.Client{
			Timeout: timeout,
		},
	}
}

func (c *UserSSOAuthClient) Authenticate(ctx context.Context, authorization string) (*AuthenticatedUser, error) {
	token, err := extractBearerToken(authorization)
	if err != nil {
		return nil, err
	}
	if strings.TrimSpace(c.baseURL) == "" {
		return nil, &UserAuthError{StatusCode: http.StatusServiceUnavailable, Message: "user-service base URL is not configured"}
	}

	req, err := http.NewRequestWithContext(ctx, http.MethodGet, strings.TrimRight(c.baseURL, "/")+"/api/users/profile/me", nil)
	if err != nil {
		return nil, &UserAuthError{StatusCode: http.StatusServiceUnavailable, Message: "failed to build user-service auth request"}
	}
	req.Header.Set("Authorization", "Bearer "+token)
	req.Header.Set("Accept", "application/json")

	resp, err := c.httpClient.Do(req)
	if err != nil {
		return nil, &UserAuthError{StatusCode: http.StatusServiceUnavailable, Message: "user-service SSO is unavailable"}
	}
	defer resp.Body.Close()

	if resp.StatusCode >= 400 {
		message := extractUserServiceError(resp, "failed to authenticate against user-service")
		switch resp.StatusCode {
		case http.StatusBadRequest, http.StatusUnauthorized, http.StatusForbidden:
			return nil, &UserAuthError{StatusCode: resp.StatusCode, Message: message}
		default:
			if resp.StatusCode >= 500 {
				return nil, &UserAuthError{StatusCode: http.StatusServiceUnavailable, Message: message}
			}
			return nil, &UserAuthError{StatusCode: http.StatusBadGateway, Message: message}
		}
	}

	var payload struct {
		ID       string   `json:"id"`
		Email    string   `json:"email"`
		Enable   bool     `json:"enable"`
		Locked   bool     `json:"locked"`
		SafeMode bool     `json:"safeMode"`
		Roles    []string `json:"roles"`
	}
	if err := json.NewDecoder(resp.Body).Decode(&payload); err != nil {
		return nil, &UserAuthError{StatusCode: http.StatusBadGateway, Message: "user-service returned invalid profile payload"}
	}

	userID, err := uuid.Parse(strings.TrimSpace(payload.ID))
	if err != nil {
		return nil, &UserAuthError{StatusCode: http.StatusBadGateway, Message: "user-service profile id is invalid"}
	}
	email := strings.ToLower(strings.TrimSpace(payload.Email))
	if email == "" {
		return nil, &UserAuthError{StatusCode: http.StatusBadGateway, Message: "user-service profile email is required"}
	}
	if !payload.Enable {
		return nil, &UserAuthError{StatusCode: http.StatusForbidden, Message: "disabled users cannot access moderation"}
	}
	if payload.Locked {
		return nil, &UserAuthError{StatusCode: http.StatusForbidden, Message: "locked users cannot access moderation"}
	}

	return &AuthenticatedUser{
		UserID:   userID,
		Email:    email,
		Roles:    normalizeRoles(payload.Roles),
		SafeMode: payload.SafeMode,
	}, nil
}

func extractBearerToken(authorization string) (string, error) {
	rawValue := strings.TrimSpace(authorization)
	if rawValue == "" {
		return "", &UserAuthError{StatusCode: http.StatusUnauthorized, Message: "Authorization Bearer token is required"}
	}
	parts := strings.SplitN(rawValue, " ", 2)
	if len(parts) != 2 || !strings.EqualFold(strings.TrimSpace(parts[0]), "Bearer") || strings.TrimSpace(parts[1]) == "" {
		return "", &UserAuthError{StatusCode: http.StatusUnauthorized, Message: "Authorization Bearer token is required"}
	}
	return strings.TrimSpace(parts[1]), nil
}

func extractUserServiceError(resp *http.Response, fallback string) string {
	if resp == nil || resp.Body == nil {
		return fallback
	}
	var payload map[string]any
	if err := json.NewDecoder(resp.Body).Decode(&payload); err != nil {
		return fallback
	}
	for _, key := range []string{"detail", "error", "message"} {
		if value, ok := payload[key]; ok {
			message := strings.TrimSpace(fmt.Sprint(value))
			if message != "" {
				return message
			}
		}
	}
	return fallback
}

func normalizeRoles(raw []string) []string {
	normalized := make([]string, 0, len(raw))
	seen := make(map[string]struct{}, len(raw))
	for _, role := range raw {
		item := normalizeRoleName(role)
		if item == "" {
			continue
		}
		if _, ok := seen[item]; ok {
			continue
		}
		seen[item] = struct{}{}
		normalized = append(normalized, item)
	}
	return normalized
}

func normalizeRoleName(role string) string {
	candidate := strings.ToUpper(strings.TrimSpace(role))
	if candidate == "" {
		return ""
	}
	if !strings.HasPrefix(candidate, "ROLE_") {
		candidate = "ROLE_" + candidate
	}
	return candidate
}
