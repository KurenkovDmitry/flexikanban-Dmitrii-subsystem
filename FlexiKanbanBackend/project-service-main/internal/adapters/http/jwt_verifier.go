package http

import (
	"crypto/rsa"
	"crypto/x509"
	"encoding/base64"
	"encoding/json"
	"encoding/pem"
	"errors"
	"fmt"
	"math/big"
	"net/http"
	"net/url"
	"strings"
	"sync"
	"time"

	"github.com/golang-jwt/jwt/v5"
	"github.com/google/uuid"
)

type JWTVerifierConfig struct {
	Issuer       string
	Audience     string
	JWKSURL      string
	PublicKeyPEM string
	JWKSCacheTTL time.Duration
	HTTPTimeout  time.Duration
}

type AccessIdentity struct {
	UserID                uuid.UUID
	SessionID             uuid.UUID
	SafeMode              bool
	ActAs                 bool
	ImpersonatedBy        string
	DeleteAccess          bool
	DeleteAccessExpiresAt time.Time
}

type JWTVerifier struct {
	issuer       string
	audience     string
	jwksURL      string
	jwksCacheTTL time.Duration
	httpClient   *http.Client

	staticPublicKey *rsa.PublicKey

	mu          sync.RWMutex
	jwksKeys    map[string]*rsa.PublicKey
	jwksFetched time.Time
}

type accessTokenClaims struct {
	UserID                string `json:"user_id"`
	SessionID             string `json:"session_id"`
	SafeMode              bool   `json:"safe_mode"`
	ActAs                 bool   `json:"act_as"`
	ImpersonatedBy        string `json:"impersonated_by"`
	DeleteAccess          bool   `json:"delete_access"`
	DeleteAccessExpiresAt string `json:"delete_access_expires_at"`
	jwt.RegisteredClaims
}

type jwksDocument struct {
	Keys []jwkKey `json:"keys"`
}

type jwkKey struct {
	KeyType   string `json:"kty"`
	KeyID     string `json:"kid"`
	Use       string `json:"use"`
	Algorithm string `json:"alg"`
	N         string `json:"n"`
	E         string `json:"e"`
}

func NewJWTVerifier(cfg JWTVerifierConfig) (*JWTVerifier, error) {
	issuer := strings.TrimSpace(cfg.Issuer)
	if issuer == "" {
		return nil, errors.New("jwt issuer is required")
	}
	audience := strings.TrimSpace(cfg.Audience)
	if audience == "" {
		return nil, errors.New("jwt audience is required")
	}

	httpTimeout := cfg.HTTPTimeout
	if httpTimeout <= 0 {
		httpTimeout = 3 * time.Second
	}
	cacheTTL := cfg.JWKSCacheTTL
	if cacheTTL <= 0 {
		cacheTTL = 10 * time.Minute
	}

	verifier := &JWTVerifier{
		issuer:       issuer,
		audience:     audience,
		jwksURL:      strings.TrimSpace(cfg.JWKSURL),
		jwksCacheTTL: cacheTTL,
		httpClient: &http.Client{
			Timeout: httpTimeout,
		},
	}

	pemValue := strings.TrimSpace(cfg.PublicKeyPEM)
	if pemValue != "" {
		key, err := parseRSAPublicKeyFromPEM(pemValue)
		if err != nil {
			return nil, fmt.Errorf("parse AUTH_JWT_PUBLIC_KEY_PEM: %w", err)
		}
		verifier.staticPublicKey = key
		return verifier, nil
	}

	if verifier.jwksURL == "" {
		return nil, errors.New("either AUTH_JWT_PUBLIC_KEY_PEM or AUTH_JWT_JWKS_URL must be configured")
	}
	if err := validateJWKSURL(verifier.jwksURL); err != nil {
		return nil, err
	}
	if err := verifier.refreshJWKS(); err != nil {
		// Не валим сервис на временной недоступности auth/user-service.
		// Ключи будут дочитаны лениво при первой валидации bearer-токена.
		return verifier, nil
	}
	return verifier, nil
}

func (v *JWTVerifier) VerifyAccessToken(rawToken string) (AccessIdentity, error) {
	token := strings.TrimSpace(rawToken)
	if token == "" {
		return AccessIdentity{}, errors.New("empty bearer token")
	}

	claims := &accessTokenClaims{}
	parsed, err := jwt.ParseWithClaims(
		token,
		claims,
		v.keyFunc,
		jwt.WithIssuer(v.issuer),
		jwt.WithAudience(v.audience),
		jwt.WithValidMethods([]string{jwt.SigningMethodRS256.Alg()}),
		jwt.WithLeeway(5*time.Second),
	)
	if err != nil {
		return AccessIdentity{}, err
	}
	if parsed == nil || !parsed.Valid {
		return AccessIdentity{}, errors.New("invalid token")
	}

	userID, err := uuid.Parse(strings.TrimSpace(claims.UserID))
	if err != nil {
		return AccessIdentity{}, errors.New("user_id claim is invalid")
	}

	sessionID, err := parseOptionalUUIDClaim(claims.SessionID)
	if err != nil {
		return AccessIdentity{}, errors.New("session_id claim is invalid")
	}

	deleteAccessExpiresAt, err := parseOptionalTimeClaim(claims.DeleteAccessExpiresAt)
	if err != nil {
		return AccessIdentity{}, errors.New("delete_access_expires_at claim is invalid")
	}

	return AccessIdentity{
		UserID:                userID,
		SessionID:             sessionID,
		SafeMode:              claims.SafeMode,
		ActAs:                 claims.ActAs,
		ImpersonatedBy:        strings.TrimSpace(claims.ImpersonatedBy),
		DeleteAccess:          claims.DeleteAccess,
		DeleteAccessExpiresAt: deleteAccessExpiresAt,
	}, nil
}

func parseOptionalTimeClaim(raw string) (time.Time, error) {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return time.Time{}, nil
	}
	if parsed, err := time.Parse(time.RFC3339Nano, trimmed); err == nil {
		return parsed.UTC(), nil
	}
	parsed, err := time.Parse(time.RFC3339, trimmed)
	if err != nil {
		return time.Time{}, err
	}
	return parsed.UTC(), nil
}

func parseOptionalUUIDClaim(raw string) (uuid.UUID, error) {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return uuid.Nil, nil
	}
	return uuid.Parse(trimmed)
}

func (v *JWTVerifier) keyFunc(token *jwt.Token) (interface{}, error) {
	if token == nil {
		return nil, errors.New("token is nil")
	}
	if token.Method == nil || token.Method.Alg() != jwt.SigningMethodRS256.Alg() {
		return nil, errors.New("unsupported signing algorithm")
	}

	if v.staticPublicKey != nil {
		return v.staticPublicKey, nil
	}

	kid, _ := token.Header["kid"].(string)
	kid = strings.TrimSpace(kid)
	if kid == "" {
		return nil, errors.New("token header kid is missing")
	}
	return v.keyByID(kid)
}

func (v *JWTVerifier) keyByID(kid string) (*rsa.PublicKey, error) {
	now := time.Now()

	v.mu.RLock()
	key := v.jwksKeys[kid]
	lastFetch := v.jwksFetched
	cacheTTL := v.jwksCacheTTL
	v.mu.RUnlock()

	cacheExpired := lastFetch.IsZero() || now.Sub(lastFetch) >= cacheTTL
	if key != nil && !cacheExpired {
		return key, nil
	}

	if err := v.refreshJWKS(); err != nil {
		// Fail open for stale cache to keep service alive during temporary JWKS outages.
		if key != nil {
			return key, nil
		}
		return nil, err
	}

	v.mu.RLock()
	refreshed := v.jwksKeys[kid]
	v.mu.RUnlock()
	if refreshed == nil {
		return nil, fmt.Errorf("kid %q was not found in jwks", kid)
	}
	return refreshed, nil
}

func (v *JWTVerifier) refreshJWKS() error {
	if strings.TrimSpace(v.jwksURL) == "" {
		return errors.New("jwks url is empty")
	}

	req, err := http.NewRequest(http.MethodGet, v.jwksURL, nil)
	if err != nil {
		return err
	}

	resp, err := v.httpClient.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()

	if resp.StatusCode != http.StatusOK {
		return fmt.Errorf("jwks request failed with status %d", resp.StatusCode)
	}

	var doc jwksDocument
	if err := json.NewDecoder(resp.Body).Decode(&doc); err != nil {
		return err
	}
	if len(doc.Keys) == 0 {
		return errors.New("jwks has no keys")
	}

	parsed := make(map[string]*rsa.PublicKey, len(doc.Keys))
	for _, key := range doc.Keys {
		if strings.TrimSpace(key.KeyType) != "RSA" {
			continue
		}
		if use := strings.TrimSpace(key.Use); use != "" && use != "sig" {
			continue
		}
		if alg := strings.TrimSpace(key.Algorithm); alg != "" && alg != "RS256" {
			continue
		}
		kid := strings.TrimSpace(key.KeyID)
		if kid == "" {
			continue
		}
		rsaKey, err := parseJWKRSAPublicKey(key.N, key.E)
		if err != nil {
			continue
		}
		parsed[kid] = rsaKey
	}
	if len(parsed) == 0 {
		return errors.New("jwks contains no usable RSA keys")
	}

	v.mu.Lock()
	v.jwksKeys = parsed
	v.jwksFetched = time.Now()
	v.mu.Unlock()
	return nil
}

func validateJWKSURL(raw string) error {
	parsed, err := url.Parse(strings.TrimSpace(raw))
	if err != nil {
		return fmt.Errorf("parse AUTH_JWT_JWKS_URL: %w", err)
	}
	if parsed.Scheme == "" || parsed.Host == "" {
		return errors.New("AUTH_JWT_JWKS_URL must be an absolute URL")
	}
	return nil
}

func parseRSAPublicKeyFromPEM(raw string) (*rsa.PublicKey, error) {
	normalized := strings.ReplaceAll(raw, `\n`, "\n")
	block, _ := pem.Decode([]byte(normalized))
	if block == nil {
		return nil, errors.New("pem decode failed")
	}

	if parsed, err := x509.ParsePKIXPublicKey(block.Bytes); err == nil {
		if rsaKey, ok := parsed.(*rsa.PublicKey); ok {
			return rsaKey, nil
		}
		return nil, errors.New("public key is not RSA")
	}

	if rsaKey, err := x509.ParsePKCS1PublicKey(block.Bytes); err == nil {
		return rsaKey, nil
	}

	if cert, err := x509.ParseCertificate(block.Bytes); err == nil {
		if rsaKey, ok := cert.PublicKey.(*rsa.PublicKey); ok {
			return rsaKey, nil
		}
	}

	return nil, errors.New("unsupported pem format")
}

func parseJWKRSAPublicKey(nValue string, eValue string) (*rsa.PublicKey, error) {
	modulusBytes, err := base64.RawURLEncoding.DecodeString(strings.TrimSpace(nValue))
	if err != nil {
		return nil, fmt.Errorf("decode n: %w", err)
	}
	exponentBytes, err := base64.RawURLEncoding.DecodeString(strings.TrimSpace(eValue))
	if err != nil {
		return nil, fmt.Errorf("decode e: %w", err)
	}
	if len(modulusBytes) == 0 || len(exponentBytes) == 0 {
		return nil, errors.New("jwk n/e cannot be empty")
	}

	exponent := 0
	for _, b := range exponentBytes {
		exponent = exponent<<8 + int(b)
	}
	if exponent <= 0 {
		return nil, errors.New("invalid jwk exponent")
	}

	key := &rsa.PublicKey{
		N: new(big.Int).SetBytes(modulusBytes),
		E: exponent,
	}
	if key.N.Sign() <= 0 {
		return nil, errors.New("invalid jwk modulus")
	}
	return key, nil
}
