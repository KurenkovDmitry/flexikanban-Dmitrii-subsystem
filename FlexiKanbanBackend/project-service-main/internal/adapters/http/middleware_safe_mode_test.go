package http

import (
	"context"
	"crypto/hmac"
	"crypto/rand"
	"crypto/rsa"
	"crypto/sha256"
	"fmt"
	"net/http"
	"net/http/httptest"
	"strconv"
	"strings"
	"testing"
	"time"

	"github.com/golang-jwt/jwt/v5"
	"github.com/google/uuid"
	"project-service-main/internal/domain"
)

const testAdminPanelSigningSecret = "test-admin-panel-signing-secret"

func TestResolveRequestIdentity_BearerSafeModeClaim(t *testing.T) {
	t.Parallel()

	expectedUserID := uuid.New()
	verifier, token := newTestVerifierAndToken(t, expectedUserID, true)
	req := httptest.NewRequest(http.MethodGet, "http://example.com/projects", nil)
	req.Header.Set("Authorization", "Bearer "+token)

	identity, err := resolveRequestIdentity(req, verifier, "", nil)
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if identity.UserID != expectedUserID {
		t.Fatalf("input.userID=%s expected.userID=%s actual.userID=%s", expectedUserID, expectedUserID, identity.UserID)
	}
	if !identity.SafeMode {
		t.Fatalf("input.claim.safe_mode=true expected.safeMode=true actual.safeMode=false")
	}
}

func TestResolveRequestIdentity_BearerSafeModeOverrideFromHeaderIsIgnored(t *testing.T) {
	t.Parallel()

	expectedUserID := uuid.New()
	verifier, token := newTestVerifierAndToken(t, expectedUserID, false)
	req := httptest.NewRequest(http.MethodGet, "http://example.com/projects", nil)
	req.Header.Set("Authorization", "Bearer "+token)
	req.Header.Set("X-User-Safe-Mode", "true")

	identity, err := resolveRequestIdentity(req, verifier, "", nil)
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if identity.SafeMode {
		t.Fatalf("input.claim.safe_mode=false input.header.X-User-Safe-Mode=true expected.safeMode=false actual.safeMode=true")
	}
}

func TestResolveRequestIdentity_BearerSafeModeOverrideFromQueryIsIgnored(t *testing.T) {
	t.Parallel()

	expectedUserID := uuid.New()
	verifier, token := newTestVerifierAndToken(t, expectedUserID, false)
	req := httptest.NewRequest(http.MethodGet, "http://example.com/projects?safe_mode=true", nil)
	req.Header.Set("Authorization", "Bearer "+token)

	identity, err := resolveRequestIdentity(req, verifier, "", nil)
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if identity.SafeMode {
		t.Fatalf("input.claim.safe_mode=false input.query.safe_mode=true expected.safeMode=false actual.safeMode=true")
	}
}

func TestResolveRequestIdentity_TrustedInternalSafeModeOverride(t *testing.T) {
	t.Parallel()

	expectedUserID := uuid.New()
	req := httptest.NewRequest(http.MethodGet, "http://example.com/projects", nil)
	req.Header.Set("X-Internal-Token", "trusted-secret")
	req.Header.Set("X-User-Id", expectedUserID.String())
	req.Header.Set("X-Safe-Mode", "true")

	identity, err := resolveRequestIdentity(req, nil, "trusted-secret", nil)
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if identity.UserID != expectedUserID {
		t.Fatalf("input.userID=%s expected.userID=%s actual.userID=%s", expectedUserID, expectedUserID, identity.UserID)
	}
	if !identity.SafeMode {
		t.Fatalf("input.header.X-Safe-Mode=true expected.safeMode=true actual.safeMode=false")
	}
}

func TestResolveRequestIdentity_BearerSafeModeResolvedFromResolver(t *testing.T) {
	t.Parallel()

	expectedUserID := uuid.New()
	verifier, token := newTestVerifierAndToken(t, expectedUserID, true)
	req := httptest.NewRequest(http.MethodGet, "http://example.com/projects", nil)
	req.Header.Set("Authorization", "Bearer "+token)

	identity, err := resolveRequestIdentity(req, verifier, "", staticSafeModeResolver{value: false})
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if identity.SafeMode {
		t.Fatalf("input.claim.safe_mode=true input.resolver.safeMode=false expected.safeMode=false actual.safeMode=true")
	}
}

func TestResolveRequestIdentity_BearerImpersonationClaims(t *testing.T) {
	t.Parallel()

	expectedUserID := uuid.New()
	expiresAt := time.Now().UTC().Add(30 * time.Minute).Truncate(time.Second)
	verifier, token := newTestVerifierAndTokenWithOptions(t, testTokenOptions{
		userID:                expectedUserID,
		safeMode:              true,
		actAs:                 true,
		impersonatedBy:        "admin@example.com",
		deleteAccess:          true,
		deleteAccessExpiresAt: expiresAt,
	})
	req := httptest.NewRequest(http.MethodGet, "http://example.com/projects", nil)
	req.Header.Set("Authorization", "Bearer "+token)

	identity, err := resolveRequestIdentity(req, verifier, "", nil)
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if !identity.ActAs {
		t.Fatalf("expected impersonation flag to be true")
	}
	if identity.ImpersonatedBy != "admin@example.com" {
		t.Fatalf("expected impersonatedBy=admin@example.com actual=%s", identity.ImpersonatedBy)
	}
	if !identity.DeleteAccess {
		t.Fatalf("expected delete access to be true")
	}
	if !identity.DeleteAccessExpiresAt.Equal(expiresAt) {
		t.Fatalf("expected.deleteAccessExpiresAt=%s actual=%s", expiresAt, identity.DeleteAccessExpiresAt)
	}
}

func TestRequestAuthMiddleware_AppliesToUserChatTokenRoute(t *testing.T) {
	t.Parallel()

	expectedUserID := uuid.New()
	verifier, token := newTestVerifierAndToken(t, expectedUserID, false)

	handler := RequestAuthMiddleware(verifier, "", nil)(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		actualUserID, ok := requestUserIDFromContext(r.Context())
		if !ok {
			t.Fatalf("expected request user id in context")
		}
		if actualUserID != expectedUserID {
			t.Fatalf("expected.userID=%s actual.userID=%s", expectedUserID, actualUserID)
		}
		w.WriteHeader(http.StatusNoContent)
	}))

	req := httptest.NewRequest(http.MethodPost, "http://example.com/chats/user/dm-chat-id/token", nil)
	req.Header.Set("Authorization", "Bearer "+token)

	rec := httptest.NewRecorder()
	handler.ServeHTTP(rec, req)

	if rec.Code != http.StatusNoContent {
		t.Fatalf("expected status=%d actual=%d body=%s", http.StatusNoContent, rec.Code, rec.Body.String())
	}
}

func TestRequestAuthMiddleware_TrustedProjectListRequiresAdminPanelAttestation(t *testing.T) {
	t.Parallel()

	expectedUserID := uuid.New()
	handler := RequestAuthMiddleware(nil, "trusted-secret", nil, testAdminPanelSigningSecret)(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		t.Fatalf("handler must not be called without admin-panel attestation")
	}))

	req := httptest.NewRequest(http.MethodGet, "http://example.com/projects", nil)
	req.Header.Set("X-Internal-Token", "trusted-secret")
	req.Header.Set("X-User-Id", expectedUserID.String())

	rec := httptest.NewRecorder()
	handler.ServeHTTP(rec, req)

	if rec.Code != http.StatusForbidden {
		t.Fatalf("expected.status=%d actual.status=%d body=%s", http.StatusForbidden, rec.Code, rec.Body.String())
	}
}

func TestRequestAuthMiddleware_TrustedProjectListAcceptsAdminPanelAttestation(t *testing.T) {
	t.Parallel()

	expectedUserID := uuid.New()
	handler := RequestAuthMiddleware(nil, "trusted-secret", nil, testAdminPanelSigningSecret)(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		actualUserID, ok := requestUserIDFromContext(r.Context())
		if !ok {
			t.Fatalf("expected request user id in context")
		}
		if actualUserID != expectedUserID {
			t.Fatalf("expected.userID=%s actual.userID=%s", expectedUserID, actualUserID)
		}
		w.WriteHeader(http.StatusNoContent)
	}))

	req := httptest.NewRequest(http.MethodGet, "http://example.com/projects", nil)
	req.Header.Set("X-Internal-Token", "trusted-secret")
	req.Header.Set("X-User-Id", expectedUserID.String())
	setTestAdminPanelHeaders(req)

	rec := httptest.NewRecorder()
	handler.ServeHTTP(rec, req)

	if rec.Code != http.StatusNoContent {
		t.Fatalf("expected.status=%d actual.status=%d body=%s", http.StatusNoContent, rec.Code, rec.Body.String())
	}
}

func TestRequestAuthMiddleware_TrustedAvatarRouteDoesNotRequireAdminPanelAttestation(t *testing.T) {
	t.Parallel()

	expectedUserID := uuid.New()
	handler := RequestAuthMiddleware(nil, "trusted-secret", nil, testAdminPanelSigningSecret)(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		actualUserID, ok := requestUserIDFromContext(r.Context())
		if !ok {
			t.Fatalf("expected request user id in context")
		}
		if actualUserID != expectedUserID {
			t.Fatalf("expected.userID=%s actual.userID=%s", expectedUserID, actualUserID)
		}
		w.WriteHeader(http.StatusNoContent)
	}))

	req := httptest.NewRequest(http.MethodGet, "http://example.com/projects/"+uuid.New().String()+"/avatar", nil)
	req.Header.Set("X-Internal-Token", "trusted-secret")
	req.Header.Set("X-User-Id", expectedUserID.String())

	rec := httptest.NewRecorder()
	handler.ServeHTTP(rec, req)

	if rec.Code != http.StatusNoContent {
		t.Fatalf("expected.status=%d actual.status=%d body=%s", http.StatusNoContent, rec.Code, rec.Body.String())
	}
}

func TestResolveRequestIdentity_BearerReturnsUnauthorizedWhenSessionRejectedByResolver(t *testing.T) {
	t.Parallel()

	expectedUserID := uuid.New()
	verifier, token := newTestVerifierAndTokenWithOptions(t, testTokenOptions{
		userID:    expectedUserID,
		safeMode:  false,
		sessionID: uuid.New(),
	})
	req := httptest.NewRequest(http.MethodGet, "http://example.com/projects", nil)
	req.Header.Set("Authorization", "Bearer "+token)

	_, err := resolveRequestIdentity(req, verifier, "", rejectingSafeModeResolver{})
	if err == nil {
		t.Fatalf("expected unauthorized error when resolver rejects revoked session")
	}
	if err != domain.ErrUnauthorized {
		t.Fatalf("expected domain.ErrUnauthorized actual=%v", err)
	}
}

func setTestAdminPanelHeaders(req *http.Request) {
	timestamp := strconv.FormatInt(time.Now().Unix(), 10)
	email := "admin@example.com"
	role := "admin"
	payload := strings.Join([]string{"admin-panel", email, role, timestamp}, "\n")
	mac := hmac.New(sha256.New, []byte(testAdminPanelSigningSecret))
	_, _ = mac.Write([]byte(payload))

	req.Header.Set("X-Admin-Panel", "admin-panel")
	req.Header.Set("X-Admin-Panel-Email", email)
	req.Header.Set("X-Admin-Panel-Role", role)
	req.Header.Set("X-Admin-Panel-Timestamp", timestamp)
	req.Header.Set("X-Admin-Panel-Signature", fmt.Sprintf("%x", mac.Sum(nil)))
}

func newTestVerifierAndToken(t *testing.T, userID uuid.UUID, safeMode bool) (*JWTVerifier, string) {
	return newTestVerifierAndTokenWithOptions(t, testTokenOptions{
		userID:   userID,
		safeMode: safeMode,
	})
}

type testTokenOptions struct {
	userID                uuid.UUID
	sessionID             uuid.UUID
	safeMode              bool
	actAs                 bool
	impersonatedBy        string
	deleteAccess          bool
	deleteAccessExpiresAt time.Time
}

func newTestVerifierAndTokenWithOptions(t *testing.T, opts testTokenOptions) (*JWTVerifier, string) {
	t.Helper()

	privateKey, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		t.Fatalf("generate rsa key: %v", err)
	}

	issuer := "http://issuer.test"
	audience := "flexikanban-services"
	now := time.Now().UTC()
	claims := jwt.MapClaims{
		"user_id":         opts.userID.String(),
		"safe_mode":       opts.safeMode,
		"act_as":          opts.actAs,
		"impersonated_by": opts.impersonatedBy,
		"delete_access":   opts.deleteAccess,
		"delete_access_expires_at": func() string {
			if opts.deleteAccessExpiresAt.IsZero() {
				return ""
			}
			return opts.deleteAccessExpiresAt.Format(time.RFC3339Nano)
		}(),
		"iss": issuer,
		"aud": audience,
		"iat": now.Unix(),
		"exp": now.Add(5 * time.Minute).Unix(),
	}
	if opts.sessionID != uuid.Nil {
		claims["session_id"] = opts.sessionID.String()
	}

	token := jwt.NewWithClaims(jwt.SigningMethodRS256, claims)
	token.Header["kid"] = "test-key"

	signed, err := token.SignedString(privateKey)
	if err != nil {
		t.Fatalf("sign token: %v", err)
	}

	verifier := &JWTVerifier{
		issuer:          issuer,
		audience:        audience,
		staticPublicKey: &privateKey.PublicKey,
	}
	return verifier, signed
}

type staticSafeModeResolver struct {
	value bool
}

func (s staticSafeModeResolver) ResolveSafeMode(_ context.Context, _ uuid.UUID, _ string, _ uuid.UUID) (bool, error) {
	return s.value, nil
}

type rejectingSafeModeResolver struct{}

func (rejectingSafeModeResolver) ResolveSafeMode(_ context.Context, _ uuid.UUID, _ string, _ uuid.UUID) (bool, error) {
	return false, ErrUserServiceAccessRejected
}
