package http

import (
	"crypto/hmac"
	"crypto/sha256"
	"fmt"
	stdhttp "net/http"
	"strconv"
	"strings"
	"time"
)

const (
	adminPanelSource         = "admin-panel"
	adminPanelMaxSkewSeconds = 300
)

var adminPanelAllowedRoles = map[string]struct{}{
	"admin": {},
	"owner": {},
}

func requiresAdminPanelAttestation(r *stdhttp.Request) bool {
	if r == nil || r.URL == nil {
		return false
	}
	path := strings.TrimRight(strings.TrimSpace(r.URL.Path), "/")
	return r.Method == stdhttp.MethodGet && path == "/projects"
}

func requireAdminPanelAttestation(w stdhttp.ResponseWriter, r *stdhttp.Request, signingSecret string) bool {
	secret := strings.TrimSpace(signingSecret)
	if secret == "" {
		writeError(w, stdhttp.StatusServiceUnavailable, "admin-panel signing secret is not configured")
		return false
	}

	if strings.ToLower(strings.TrimSpace(r.Header.Get("X-Admin-Panel"))) != adminPanelSource {
		writeError(w, stdhttp.StatusForbidden, "admin-panel attestation is required")
		return false
	}

	email := strings.ToLower(strings.TrimSpace(r.Header.Get("X-Admin-Panel-Email")))
	if email == "" {
		writeError(w, stdhttp.StatusForbidden, "admin-panel email is required")
		return false
	}

	role := strings.ToLower(strings.TrimSpace(r.Header.Get("X-Admin-Panel-Role")))
	if _, ok := adminPanelAllowedRoles[role]; !ok {
		writeError(w, stdhttp.StatusForbidden, "admin-panel role must be admin or owner")
		return false
	}

	timestampRaw := strings.TrimSpace(r.Header.Get("X-Admin-Panel-Timestamp"))
	timestamp, err := strconv.ParseInt(timestampRaw, 10, 64)
	if err != nil {
		writeError(w, stdhttp.StatusForbidden, "invalid admin-panel timestamp")
		return false
	}
	if delta := time.Now().Unix() - timestamp; delta > adminPanelMaxSkewSeconds || delta < -adminPanelMaxSkewSeconds {
		writeError(w, stdhttp.StatusForbidden, "stale admin-panel attestation")
		return false
	}

	providedSignature := strings.ToLower(strings.TrimSpace(r.Header.Get("X-Admin-Panel-Signature")))
	if providedSignature == "" {
		writeError(w, stdhttp.StatusForbidden, "admin-panel signature is required")
		return false
	}

	payload := strings.Join([]string{adminPanelSource, email, role, timestampRaw}, "\n")
	expected := hmac.New(sha256.New, []byte(secret))
	_, _ = expected.Write([]byte(payload))
	expectedSignature := fmt.Sprintf("%x", expected.Sum(nil))
	if !hmac.Equal([]byte(providedSignature), []byte(expectedSignature)) {
		writeError(w, stdhttp.StatusForbidden, "invalid admin-panel signature")
		return false
	}

	return true
}
