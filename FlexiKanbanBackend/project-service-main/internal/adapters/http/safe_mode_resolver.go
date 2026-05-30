package http

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"strings"
	"sync"
	"time"

	"github.com/google/uuid"
)

var ErrUserServiceAccessRejected = errors.New("user-service rejected access token")

// SafeModeResolver resolves the latest safe mode for a specific user.
type SafeModeResolver interface {
	ResolveSafeMode(ctx context.Context, userID uuid.UUID, accessToken string, sessionID uuid.UUID) (bool, error)
}

type safeModeCacheEntry struct {
	value     bool
	expiresAt time.Time
}

type safeModeCacheKey struct {
	userID    uuid.UUID
	sessionID string
}

// UserServiceSafeModeResolver resolves safe mode from user-service internal API.
type UserServiceSafeModeResolver struct {
	internalEndpoint string
	profileEndpoint  string
	internalToken    string
	httpClient       *http.Client
	cacheTTL         time.Duration

	mu    sync.RWMutex
	cache map[safeModeCacheKey]safeModeCacheEntry
}

// NewUserServiceSafeModeResolver creates resolver, returns nil when config is incomplete.
func NewUserServiceSafeModeResolver(baseURL, internalToken string, timeout, cacheTTL time.Duration) *UserServiceSafeModeResolver {
	base := strings.TrimRight(strings.TrimSpace(baseURL), "/")
	if base == "" {
		return nil
	}
	token := strings.TrimSpace(internalToken)
	if timeout <= 0 {
		timeout = 2 * time.Second
	}
	if cacheTTL <= 0 {
		cacheTTL = 5 * time.Second
	}
	return &UserServiceSafeModeResolver{
		internalEndpoint: base + "/api/users/internal/safe-mode",
		profileEndpoint:  base + "/api/users/profile/me",
		internalToken:    token,
		httpClient: &http.Client{
			Timeout: timeout,
		},
		cacheTTL: cacheTTL,
		cache:    make(map[safeModeCacheKey]safeModeCacheEntry),
	}
}

func (r *UserServiceSafeModeResolver) ResolveSafeMode(
	ctx context.Context,
	userID uuid.UUID,
	accessToken string,
	sessionID uuid.UUID,
) (bool, error) {
	if r == nil {
		return false, fmt.Errorf("safe mode resolver is nil")
	}
	if userID == uuid.Nil {
		return false, fmt.Errorf("user id is empty")
	}

	if cached, ok := r.getCached(userID, sessionID); ok {
		return cached, nil
	}

	req, usesProfileEndpoint, err := r.buildRequest(ctx, userID, strings.TrimSpace(accessToken), sessionID)
	if err != nil {
		return false, err
	}

	resp, err := r.httpClient.Do(req)
	if err != nil {
		return false, err
	}
	defer resp.Body.Close()

	if resp.StatusCode != http.StatusOK {
		return false, classifyResolveError(resp.StatusCode, usesProfileEndpoint)
	}

	value, err := parseSafeModeResponse(resp.Body)
	if err != nil {
		return false, err
	}

	r.setCached(userID, sessionID, value)
	return value, nil
}

func (r *UserServiceSafeModeResolver) RefreshUserSafeMode(userID uuid.UUID, safeMode bool) {
	if r == nil || userID == uuid.Nil {
		return
	}
	r.setCached(userID, uuid.Nil, safeMode)
}

func (r *UserServiceSafeModeResolver) buildRequest(
	ctx context.Context,
	userID uuid.UUID,
	accessToken string,
	sessionID uuid.UUID,
) (*http.Request, bool, error) {
	if sessionID != uuid.Nil || r.internalToken == "" {
		if accessToken == "" {
			return nil, false, fmt.Errorf("access token is empty")
		}
		req, err := http.NewRequestWithContext(ctx, http.MethodGet, r.profileEndpoint, nil)
		if err != nil {
			return nil, false, err
		}
		req.Header.Set("Authorization", "Bearer "+accessToken)
		return req, true, nil
	}

	if r.internalToken != "" {
		requestURL, err := url.Parse(r.internalEndpoint)
		if err != nil {
			return nil, false, err
		}
		query := requestURL.Query()
		query.Set("userId", userID.String())
		requestURL.RawQuery = query.Encode()
		req, err := http.NewRequestWithContext(ctx, http.MethodGet, requestURL.String(), nil)
		if err != nil {
			return nil, false, err
		}
		req.Header.Set("X-Internal-Token", r.internalToken)
		return req, false, nil
	}

	return nil, false, fmt.Errorf("access token is empty")
}

func classifyResolveError(statusCode int, usesProfileEndpoint bool) error {
	if usesProfileEndpoint && (statusCode == http.StatusUnauthorized || statusCode == http.StatusForbidden) {
		return fmt.Errorf("%w: status %d", ErrUserServiceAccessRejected, statusCode)
	}
	return fmt.Errorf("user-service safe-mode status %d", statusCode)
}

func parseSafeModeResponse(body io.Reader) (bool, error) {
	var payload struct {
		SafeMode      *bool `json:"safeMode"`
		SafeModeSnake *bool `json:"safe_mode"`
	}
	if err := json.NewDecoder(body).Decode(&payload); err != nil {
		return false, err
	}

	switch {
	case payload.SafeMode != nil:
		return *payload.SafeMode, nil
	case payload.SafeModeSnake != nil:
		return *payload.SafeModeSnake, nil
	default:
		return false, fmt.Errorf("safe mode is missing in user-service response")
	}
}

func (r *UserServiceSafeModeResolver) getCached(userID uuid.UUID, sessionID uuid.UUID) (bool, bool) {
	now := time.Now()
	key := buildSafeModeCacheKey(userID, sessionID)
	r.mu.RLock()
	entry, ok := r.cache[key]
	r.mu.RUnlock()
	if !ok || now.After(entry.expiresAt) {
		if ok {
			r.mu.Lock()
			delete(r.cache, key)
			r.mu.Unlock()
		}
		return false, false
	}
	return entry.value, true
}

func (r *UserServiceSafeModeResolver) setCached(userID uuid.UUID, sessionID uuid.UUID, value bool) {
	r.mu.Lock()
	r.cache[buildSafeModeCacheKey(userID, sessionID)] = safeModeCacheEntry{
		value:     value,
		expiresAt: time.Now().Add(r.cacheTTL),
	}
	r.mu.Unlock()
}

func buildSafeModeCacheKey(userID uuid.UUID, sessionID uuid.UUID) safeModeCacheKey {
	sessionKey := ""
	if sessionID != uuid.Nil {
		sessionKey = sessionID.String()
	}
	return safeModeCacheKey{
		userID:    userID,
		sessionID: sessionKey,
	}
}
