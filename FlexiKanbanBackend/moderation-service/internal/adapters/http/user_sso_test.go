package http

import (
	"context"
	"io"
	"net/http"
	"strings"
	"testing"
	"time"
)

type roundTripFunc func(*http.Request) (*http.Response, error)

func (f roundTripFunc) RoundTrip(req *http.Request) (*http.Response, error) {
	return f(req)
}

func newTestUserSSOAuthClient(transport roundTripFunc) *UserSSOAuthClient {
	client := NewUserSSOAuthClient("http://user-service:8080", time.Second)
	client.httpClient = &http.Client{
		Timeout:   time.Second,
		Transport: transport,
	}
	return client
}

func newJSONResponse(statusCode int, body string) *http.Response {
	return &http.Response{
		StatusCode: statusCode,
		Header: http.Header{
			"Content-Type": []string{"application/json"},
		},
		Body: io.NopCloser(strings.NewReader(body)),
	}
}

func TestUserSSOAuthClient_AuthenticateRequiresBearer(t *testing.T) {
	t.Parallel()

	client := NewUserSSOAuthClient("http://user-service:8080", time.Second)
	_, err := client.Authenticate(context.Background(), "")
	if err == nil {
		t.Fatal("expected auth error for missing bearer token")
	}
	authErr, ok := err.(*UserAuthError)
	if !ok {
		t.Fatalf("expected UserAuthError actual=%T", err)
	}
	if authErr.StatusCode != http.StatusUnauthorized {
		t.Fatalf("expected status=%d actual=%d", http.StatusUnauthorized, authErr.StatusCode)
	}
}

func TestUserSSOAuthClient_AuthenticateParsesValidProfile(t *testing.T) {
	t.Parallel()

	client := newTestUserSSOAuthClient(func(req *http.Request) (*http.Response, error) {
		if req.Method != http.MethodGet {
			t.Fatalf("expected method=%s actual=%s", http.MethodGet, req.Method)
		}
		if req.URL.String() != "http://user-service:8080/api/users/profile/me" {
			t.Fatalf("expected profile endpoint actual=%s", req.URL.String())
		}
		if got := req.Header.Get("Authorization"); got != "Bearer access-token" {
			t.Fatalf("expected authorization header to be forwarded actual=%q", got)
		}
		if got := req.Header.Get("Accept"); got != "application/json" {
			t.Fatalf("expected accept header actual=%q", got)
		}
		return newJSONResponse(http.StatusOK, `{
			"id":"11111111-1111-1111-1111-111111111111",
			"email":"User@Example.com",
			"enable":true,
			"locked":false,
			"safeMode":true,
			"roles":["admin","ROLE_USER"]
		}`), nil
	})

	user, err := client.Authenticate(context.Background(), "Bearer access-token")
	if err != nil {
		t.Fatalf("expected nil error actual=%v", err)
	}
	if user.Email != "user@example.com" {
		t.Fatalf("expected normalized email actual=%q", user.Email)
	}
	if !user.HasRole("admin") || !user.HasRole("ROLE_USER") {
		t.Fatalf("expected roles to include ROLE_ADMIN and ROLE_USER actual=%v", user.Roles)
	}
	if !user.SafeMode {
		t.Fatal("expected safe mode to be true")
	}
}

func TestUserSSOAuthClient_AuthenticateRejectsLockedUser(t *testing.T) {
	t.Parallel()

	client := newTestUserSSOAuthClient(func(req *http.Request) (*http.Response, error) {
		return newJSONResponse(http.StatusOK, `{
			"id":"11111111-1111-1111-1111-111111111111",
			"email":"user@example.com",
			"enable":true,
			"locked":true,
			"roles":["ROLE_USER"]
		}`), nil
	})

	_, err := client.Authenticate(context.Background(), "Bearer access-token")
	if err == nil {
		t.Fatal("expected auth error for locked user")
	}
	authErr, ok := err.(*UserAuthError)
	if !ok {
		t.Fatalf("expected UserAuthError actual=%T", err)
	}
	if authErr.StatusCode != http.StatusForbidden {
		t.Fatalf("expected status=%d actual=%d", http.StatusForbidden, authErr.StatusCode)
	}
}

func TestUserSSOAuthClient_AuthenticatePropagatesUnauthorized(t *testing.T) {
	t.Parallel()

	client := newTestUserSSOAuthClient(func(req *http.Request) (*http.Response, error) {
		return newJSONResponse(http.StatusUnauthorized, `{"error":"bad token"}`), nil
	})

	_, err := client.Authenticate(context.Background(), "Bearer bad-token")
	if err == nil {
		t.Fatal("expected auth error for unauthorized upstream response")
	}
	authErr, ok := err.(*UserAuthError)
	if !ok {
		t.Fatalf("expected UserAuthError actual=%T", err)
	}
	if authErr.StatusCode != http.StatusUnauthorized {
		t.Fatalf("expected status=%d actual=%d", http.StatusUnauthorized, authErr.StatusCode)
	}
	if authErr.Error() != "bad token" {
		t.Fatalf("expected propagated message actual=%q", authErr.Error())
	}
}
