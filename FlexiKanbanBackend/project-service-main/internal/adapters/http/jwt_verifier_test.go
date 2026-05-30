package http

import (
	"crypto/rand"
	"crypto/rsa"
	"encoding/base64"
	"encoding/json"
	"io"
	"net/http"
	"strings"
	"sync/atomic"
	"testing"
	"time"

	"github.com/golang-jwt/jwt/v5"
	"github.com/google/uuid"
)

func TestNewJWTVerifier_AllowsStartupWhenInitialJWKSFetchFails(t *testing.T) {
	t.Parallel()

	verifier, err := NewJWTVerifier(JWTVerifierConfig{
		Issuer:       "http://issuer.test",
		Audience:     "flexikanban-services",
		JWKSURL:      "http://127.0.0.1:1/.well-known/jwks.json",
		JWKSCacheTTL: time.Minute,
		HTTPTimeout:  time.Second,
	})
	if err != nil {
		t.Fatalf("expected verifier to tolerate initial jwks outage, got error: %v", err)
	}
	if verifier == nil {
		t.Fatalf("expected verifier instance to be created")
	}
}

func TestJWTVerifier_VerifyAccessTokenRefreshesJWKSOnDemandAfterStartupOutage(t *testing.T) {
	t.Parallel()

	privateKey, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		t.Fatalf("generate rsa key: %v", err)
	}

	userID := uuid.New()
	issuer := "http://issuer.test"
	audience := "flexikanban-services"
	kid := "test-kid"
	token := buildSignedAccessToken(t, privateKey, kid, issuer, audience, userID)

	verifier, err := NewJWTVerifier(JWTVerifierConfig{
		Issuer:       issuer,
		Audience:     audience,
		JWKSURL:      "http://127.0.0.1:1/.well-known/jwks.json",
		JWKSCacheTTL: time.Minute,
		HTTPTimeout:  time.Second,
	})
	if err != nil {
		t.Fatalf("unexpected verifier init error: %v", err)
	}

	var requestCount atomic.Int32
	verifier.httpClient = &http.Client{
		Timeout: time.Second,
		Transport: jwtVerifierRoundTripFunc(func(req *http.Request) (*http.Response, error) {
			requestCount.Add(1)
			return &http.Response{
				StatusCode: http.StatusOK,
				Header:     http.Header{"Content-Type": []string{"application/json"}},
				Body:       io.NopCloser(strings.NewReader(buildJWKSResponse(t, kid, &privateKey.PublicKey))),
				Request:    req,
			}, nil
		}),
	}

	identity, err := verifier.VerifyAccessToken(token)
	if err != nil {
		t.Fatalf("expected token verification to recover after jwks becomes available, got error: %v", err)
	}
	if identity.UserID != userID {
		t.Fatalf("expected.userID=%s actual.userID=%s", userID, identity.UserID)
	}
	if got := requestCount.Load(); got != 1 {
		t.Fatalf("expected one lazy jwks refresh request during verification, got %d", got)
	}
}

func TestJWTVerifier_VerifyAccessTokenExtractsSessionID(t *testing.T) {
	t.Parallel()

	privateKey, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		t.Fatalf("generate rsa key: %v", err)
	}

	userID := uuid.New()
	sessionID := uuid.New()
	issuer := "http://issuer.test"
	audience := "flexikanban-services"
	token := buildSignedAccessTokenWithSessionID(t, privateKey, "test-kid", issuer, audience, userID, sessionID)

	verifier := &JWTVerifier{
		issuer:          issuer,
		audience:        audience,
		staticPublicKey: &privateKey.PublicKey,
	}

	identity, err := verifier.VerifyAccessToken(token)
	if err != nil {
		t.Fatalf("verify token: %v", err)
	}
	if identity.SessionID != sessionID {
		t.Fatalf("expected.sessionID=%s actual.sessionID=%s", sessionID, identity.SessionID)
	}
}

func TestNewJWTVerifier_RejectsRelativeJWKSURL(t *testing.T) {
	t.Parallel()

	verifier, err := NewJWTVerifier(JWTVerifierConfig{
		Issuer:      "http://issuer.test",
		Audience:    "flexikanban-services",
		JWKSURL:     "/.well-known/jwks.json",
		HTTPTimeout: time.Second,
	})
	if err == nil {
		t.Fatalf("expected relative jwks url to be rejected, verifier=%v", verifier)
	}
}

func buildSignedAccessToken(
	t *testing.T,
	privateKey *rsa.PrivateKey,
	kid string,
	issuer string,
	audience string,
	userID uuid.UUID,
) string {
	return buildSignedAccessTokenWithSessionID(t, privateKey, kid, issuer, audience, userID, uuid.Nil)
}

func buildSignedAccessTokenWithSessionID(
	t *testing.T,
	privateKey *rsa.PrivateKey,
	kid string,
	issuer string,
	audience string,
	userID uuid.UUID,
	sessionID uuid.UUID,
) string {
	t.Helper()

	now := time.Now().UTC()
	claims := jwt.MapClaims{
		"user_id":   userID.String(),
		"safe_mode": false,
		"iss":       issuer,
		"aud":       audience,
		"iat":       now.Unix(),
		"exp":       now.Add(5 * time.Minute).Unix(),
	}
	if sessionID != uuid.Nil {
		claims["session_id"] = sessionID.String()
	}
	token := jwt.NewWithClaims(jwt.SigningMethodRS256, claims)
	token.Header["kid"] = kid

	signed, err := token.SignedString(privateKey)
	if err != nil {
		t.Fatalf("sign token: %v", err)
	}
	return signed
}

func buildJWKSResponse(t *testing.T, kid string, publicKey *rsa.PublicKey) string {
	t.Helper()

	type jwksResponse struct {
		Keys []map[string]string `json:"keys"`
	}

	payload, err := json.Marshal(jwksResponse{
		Keys: []map[string]string{
			{
				"kty": "RSA",
				"kid": kid,
				"use": "sig",
				"alg": "RS256",
				"n":   base64.RawURLEncoding.EncodeToString(publicKey.N.Bytes()),
				"e":   base64.RawURLEncoding.EncodeToString(bigEndianIntBytes(publicKey.E)),
			},
		},
	})
	if err != nil {
		t.Fatalf("marshal jwks: %v", err)
	}
	return string(payload)
}

func bigEndianIntBytes(value int) []byte {
	if value == 0 {
		return []byte{0}
	}
	var out []byte
	for current := value; current > 0; current >>= 8 {
		out = append([]byte{byte(current & 0xff)}, out...)
	}
	return out
}

type jwtVerifierRoundTripFunc func(*http.Request) (*http.Response, error)

func (f jwtVerifierRoundTripFunc) RoundTrip(req *http.Request) (*http.Response, error) {
	return f(req)
}
