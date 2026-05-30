package http

import (
	"context"
	"crypto/subtle"
	"errors"
	"net/http"
	"net/url"
	"strings"
	"time"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
)

// SecurityMiddleware applies CORS headers and basic CSRF guards.
func SecurityMiddleware(allowedOrigins []string) func(http.Handler) http.Handler {
	origins := normalizeOrigins(allowedOrigins)
	allowAll := len(origins) == 1 && origins[0] == "*"

	return func(next http.Handler) http.Handler {
		return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			origin := r.Header.Get("Origin")

			if origin != "" {
				if !originAllowed(origin, r.Host, origins, allowAll) {
					http.Error(w, domain.ErrForbidden.Error(), http.StatusForbidden)
					return
				}
				if allowAll {
					w.Header().Set("Access-Control-Allow-Origin", "*")
				} else {
					w.Header().Set("Access-Control-Allow-Origin", origin)
					w.Header().Add("Vary", "Origin")
				}
			} else if allowAll {
				w.Header().Set("Access-Control-Allow-Origin", "*")
			}

			w.Header().Set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS")
			w.Header().Set(
				"Access-Control-Allow-Headers",
				"Content-Type, Authorization, X-Requested-With, X-Internal-Token, X-User-Id, X-User-ID, X-User-Safe-Mode, X-User-SafeMode, X-Safe-Mode, X-SafeMode, X-Admin-Panel, X-Admin-Panel-Email, X-Admin-Panel-Role, X-Admin-Panel-Timestamp, X-Admin-Panel-Signature",
			)

			if r.Method == http.MethodOptions {
				w.WriteHeader(http.StatusNoContent)
				return
			}

			if requiresBodyCheck(r.Method) && r.ContentLength > 0 {
				contentType := r.Header.Get("Content-Type")
				if !strings.HasPrefix(contentType, "application/json") && !strings.HasPrefix(contentType, "multipart/form-data") {
					http.Error(w, domain.ErrUnsupported.Error(), http.StatusUnsupportedMediaType)
					return
				}
			}

			next.ServeHTTP(w, r)
		})
	}
}

// RequestAuthMiddleware validates caller identity and injects it into request context.
// External traffic must use Bearer JWT; X-User-Id headers are accepted only for trusted internal callers.
func RequestAuthMiddleware(verifier *JWTVerifier, trustedInternalToken string, safeModeResolver SafeModeResolver, adminPanelSigningSecrets ...string) func(http.Handler) http.Handler {
	trustedToken := strings.TrimSpace(trustedInternalToken)
	adminPanelSigningSecret := ""
	if len(adminPanelSigningSecrets) > 0 {
		adminPanelSigningSecret = strings.TrimSpace(adminPanelSigningSecrets[0])
	}

	return func(next http.Handler) http.Handler {
		return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			if !requiresUserAuth(r) {
				next.ServeHTTP(w, r)
				return
			}

			if isTrustedInternalRequest(r, trustedToken) && requiresAdminPanelAttestation(r) {
				if ok := requireAdminPanelAttestation(w, r, adminPanelSigningSecret); !ok {
					return
				}
			}

			identity, err := resolveRequestIdentity(r, verifier, trustedToken, safeModeResolver)
			if err != nil {
				writeUserIDError(w, err)
				return
			}

			ctx := withRequestUserID(r.Context(), identity.UserID)
			if identity.SessionID != uuid.Nil {
				ctx = withRequestAccessSessionID(ctx, identity.SessionID)
			}
			ctx = withRequestSafeMode(ctx, identity.SafeMode)
			ctx = withRequestImpersonation(ctx, requestImpersonation{
				Active:                identity.ActAs,
				ImpersonatedBy:        identity.ImpersonatedBy,
				DeleteAllowed:         identity.DeleteAccess,
				DeleteAccessExpiresAt: identity.DeleteAccessExpiresAt,
			})
			next.ServeHTTP(w, r.WithContext(ctx))
		})
	}
}

func requiresUserAuth(r *http.Request) bool {
	if r == nil {
		return false
	}
	if r.Method == http.MethodOptions {
		return false
	}

	path := strings.TrimSpace(r.URL.Path)
	if !strings.HasPrefix(path, "/projects") && !strings.HasPrefix(path, "/chats") {
		return false
	}
	if strings.HasSuffix(path, "/internal/chats/token/validate") {
		return false
	}
	if strings.HasSuffix(path, "/internal/notifications/candidates") {
		return false
	}
	// WS upgrade endpoints use dedicated short-lived websocket tokens.
	if r.Method == http.MethodGet && strings.HasSuffix(path, "/ws") {
		return false
	}
	return true
}

type requestUserIDContextKey struct{}
type requestSafeModeContextKey struct{}
type requestImpersonationContextKey struct{}
type requestAccessSessionContextKey struct{}

type requestImpersonation struct {
	Active                bool
	ImpersonatedBy        string
	DeleteAllowed         bool
	DeleteAccessExpiresAt time.Time
}

func withRequestUserID(ctx context.Context, userID uuid.UUID) context.Context {
	return context.WithValue(ctx, requestUserIDContextKey{}, userID)
}

func requestUserIDFromContext(ctx context.Context) (uuid.UUID, bool) {
	if ctx == nil {
		return uuid.Nil, false
	}
	id, ok := ctx.Value(requestUserIDContextKey{}).(uuid.UUID)
	if !ok {
		return uuid.Nil, false
	}
	return id, true
}

func withRequestSafeMode(ctx context.Context, safeMode bool) context.Context {
	return context.WithValue(ctx, requestSafeModeContextKey{}, safeMode)
}

func withRequestAccessSessionID(ctx context.Context, sessionID uuid.UUID) context.Context {
	return context.WithValue(ctx, requestAccessSessionContextKey{}, sessionID)
}

func requestAccessSessionIDFromContext(ctx context.Context) (uuid.UUID, bool) {
	if ctx == nil {
		return uuid.Nil, false
	}
	value, ok := ctx.Value(requestAccessSessionContextKey{}).(uuid.UUID)
	if !ok || value == uuid.Nil {
		return uuid.Nil, false
	}
	return value, true
}

func requestSafeModeFromContext(ctx context.Context) (bool, bool) {
	if ctx == nil {
		return false, false
	}
	value, ok := ctx.Value(requestSafeModeContextKey{}).(bool)
	if !ok {
		return false, false
	}
	return value, true
}

func withRequestImpersonation(ctx context.Context, impersonation requestImpersonation) context.Context {
	return context.WithValue(ctx, requestImpersonationContextKey{}, impersonation)
}

func requestImpersonationFromContext(ctx context.Context) (requestImpersonation, bool) {
	if ctx == nil {
		return requestImpersonation{}, false
	}
	value, ok := ctx.Value(requestImpersonationContextKey{}).(requestImpersonation)
	if !ok {
		return requestImpersonation{}, false
	}
	return value, true
}

func requiresBodyCheck(method string) bool {
	switch method {
	case http.MethodPost, http.MethodPut, http.MethodPatch, http.MethodDelete:
		return true
	default:
		return false
	}
}

func normalizeOrigins(origins []string) []string {
	if len(origins) == 0 {
		return nil
	}
	result := make([]string, 0, len(origins))
	for _, origin := range origins {
		trimmed := strings.TrimSpace(origin)
		if trimmed != "" {
			result = append(result, trimmed)
		}
	}
	return result
}

func originAllowed(origin, host string, allowed []string, allowAll bool) bool {
	if allowAll {
		return true
	}
	parsed, err := url.Parse(origin)
	if err != nil {
		return false
	}
	if len(allowed) == 0 {
		return parsed.Host == host
	}
	for _, allowedOrigin := range allowed {
		if origin == allowedOrigin {
			return true
		}
	}
	return false
}

type requestIdentity struct {
	UserID                uuid.UUID
	SessionID             uuid.UUID
	SafeMode              bool
	ActAs                 bool
	ImpersonatedBy        string
	DeleteAccess          bool
	DeleteAccessExpiresAt time.Time
}

func resolveRequestIdentity(r *http.Request, verifier *JWTVerifier, trustedInternalToken string, safeModeResolver SafeModeResolver) (requestIdentity, error) {
	if r == nil {
		return requestIdentity{}, domain.ErrUnauthorized
	}

	if token := extractBearer(r.Header.Get("Authorization")); token != "" {
		if verifier == nil {
			return requestIdentity{}, domain.ErrUnauthorized
		}
		verified, err := verifier.VerifyAccessToken(token)
		if err != nil {
			return requestIdentity{}, domain.ErrUnauthorized
		}
		safeMode := verified.SafeMode
		if safeModeResolver != nil {
			if resolved, resolveErr := safeModeResolver.ResolveSafeMode(
				r.Context(),
				verified.UserID,
				token,
				verified.SessionID,
			); resolveErr == nil {
				safeMode = resolved
			} else if errors.Is(resolveErr, ErrUserServiceAccessRejected) {
				return requestIdentity{}, domain.ErrUnauthorized
			}
		}
		return requestIdentity{
			UserID:                verified.UserID,
			SessionID:             verified.SessionID,
			SafeMode:              safeMode,
			ActAs:                 verified.ActAs,
			ImpersonatedBy:        verified.ImpersonatedBy,
			DeleteAccess:          verified.DeleteAccess,
			DeleteAccessExpiresAt: verified.DeleteAccessExpiresAt,
		}, nil
	}

	if isTrustedInternalRequest(r, trustedInternalToken) {
		id, err := userIDFromTrustedHeaders(r)
		if err != nil {
			return requestIdentity{}, err
		}
		safeMode := false
		if override, ok := requestSafeModeInternalOverride(r); ok {
			safeMode = override
		}
		return requestIdentity{
			UserID:                id,
			SessionID:             uuid.Nil,
			SafeMode:              safeMode,
			ActAs:                 false,
			ImpersonatedBy:        "",
			DeleteAccess:          false,
			DeleteAccessExpiresAt: time.Time{},
		}, nil
	}

	return requestIdentity{}, domain.ErrUnauthorized
}

func userIDFromTrustedHeaders(r *http.Request) (uuid.UUID, error) {
	if r == nil {
		return uuid.Nil, domain.ErrUnauthorized
	}

	if id, ok, err := parseUserIDHeaderCandidate(r.Header.Get("X-User-Id")); err != nil {
		return uuid.Nil, err
	} else if ok {
		return id, nil
	}
	if id, ok, err := parseUserIDHeaderCandidate(r.Header.Get("X-User-ID")); err != nil {
		return uuid.Nil, err
	} else if ok {
		return id, nil
	}

	return uuid.Nil, domain.ErrUnauthorized
}

func parseUserIDHeaderCandidate(raw string) (uuid.UUID, bool, error) {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return uuid.Nil, false, nil
	}
	id, err := uuid.Parse(trimmed)
	if err != nil {
		return uuid.Nil, false, domain.ErrInvalidUserID
	}
	return id, true, nil
}

func firstBoolHeader(r *http.Request, names ...string) bool {
	value, ok := firstBoolHeaderValue(r, names...)
	return ok && value
}

func firstBoolHeaderValue(r *http.Request, names ...string) (bool, bool) {
	if r == nil {
		return false, false
	}
	for _, name := range names {
		raw := strings.TrimSpace(r.Header.Get(name))
		if raw == "" {
			continue
		}
		switch strings.ToLower(raw) {
		case "true", "1", "yes", "on":
			return true, true
		case "false", "0", "no", "off":
			return false, true
		}
	}
	return false, false
}

func firstBoolQueryValue(r *http.Request, names ...string) (bool, bool) {
	if r == nil || r.URL == nil {
		return false, false
	}
	query := r.URL.Query()
	for _, name := range names {
		raw := strings.TrimSpace(query.Get(name))
		if raw == "" {
			continue
		}
		switch strings.ToLower(raw) {
		case "true", "1", "yes", "on":
			return true, true
		case "false", "0", "no", "off":
			return false, true
		}
	}
	return false, false
}

func requestSafeModeInternalOverride(r *http.Request) (bool, bool) {
	if value, ok := firstBoolHeaderValue(
		r,
		"X-User-Safe-Mode",
		"X-User-SafeMode",
		"X-Safe-Mode",
		"X-SafeMode",
	); ok {
		return value, true
	}
	return false, false
}

func isTrustedInternalRequest(r *http.Request, trustedInternalToken string) bool {
	if r == nil {
		return false
	}
	expected := strings.TrimSpace(trustedInternalToken)
	if expected == "" {
		return false
	}
	provided := strings.TrimSpace(r.Header.Get("X-Internal-Token"))
	if provided == "" {
		return false
	}
	return subtle.ConstantTimeCompare([]byte(expected), []byte(provided)) == 1
}

func extractBearer(raw string) string {
	const prefix = "Bearer "
	if !strings.HasPrefix(raw, prefix) {
		return ""
	}
	return strings.TrimSpace(raw[len(prefix):])
}
