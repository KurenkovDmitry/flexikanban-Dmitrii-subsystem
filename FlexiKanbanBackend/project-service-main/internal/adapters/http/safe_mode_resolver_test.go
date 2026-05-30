package http

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"net/url"
	"strings"
	"sync/atomic"
	"testing"
	"time"

	"github.com/google/uuid"
)

func TestNewUserServiceSafeModeResolver_ReturnsNilWhenConfigIncomplete(t *testing.T) {
	t.Parallel()

	if resolver := NewUserServiceSafeModeResolver("", "token", time.Second, time.Second); resolver != nil {
		t.Fatalf("input.baseURL='' expected.resolver=nil actual.resolver!=nil")
	}
	if resolver := NewUserServiceSafeModeResolver("http://user-service:8080", "", time.Second, time.Second); resolver == nil {
		t.Fatalf("input.baseURL=valid input.internalToken='' expected.resolver!=nil actual.resolver=nil")
	}
}

func TestUserServiceSafeModeResolver_ResolvesAndCaches(t *testing.T) {
	t.Parallel()

	var calls int32
	resolver := NewUserServiceSafeModeResolver("http://user-service:8080", "internal-token", time.Second, 2*time.Second)
	if resolver == nil {
		t.Fatalf("expected resolver to be created")
	}
	resolver.httpClient = &http.Client{
		Transport: roundTripFunc(func(req *http.Request) (*http.Response, error) {
			atomic.AddInt32(&calls, 1)
			if req.Header.Get("X-Internal-Token") != "internal-token" {
				return &http.Response{
					StatusCode: http.StatusForbidden,
					Body:       io.NopCloser(strings.NewReader(`{"error":"forbidden"}`)),
					Header:     make(http.Header),
					Request:    req,
				}, nil
			}

			queryUserID := req.URL.Query().Get("userId")
			body, _ := json.Marshal(map[string]interface{}{
				"userId":   queryUserID,
				"safeMode": true,
			})
			return &http.Response{
				StatusCode: http.StatusOK,
				Body:       io.NopCloser(strings.NewReader(string(body))),
				Header:     make(http.Header),
				Request:    req,
			}, nil
		}),
	}

	userID := uuid.New()
	first, err := resolver.ResolveSafeMode(context.Background(), userID, "access-token", uuid.Nil)
	if err != nil {
		t.Fatalf("first resolve error: %v", err)
	}
	second, err := resolver.ResolveSafeMode(context.Background(), userID, "access-token", uuid.Nil)
	if err != nil {
		t.Fatalf("second resolve error: %v", err)
	}
	if !first || !second {
		t.Fatalf("input.safeMode=true expected.allResolves=true actual.first=%t actual.second=%t", first, second)
	}
	if got := atomic.LoadInt32(&calls); got != 1 {
		t.Fatalf("input.cacheTTL=2s expected.serverCalls=1 actual.serverCalls=%d", got)
	}
}

func TestUserServiceSafeModeResolver_ReturnsErrorOnNonOKStatus(t *testing.T) {
	t.Parallel()

	resolver := &UserServiceSafeModeResolver{
		internalEndpoint: "http://user-service:8080/api/users/internal/safe-mode",
		profileEndpoint:  "http://user-service:8080/api/users/profile/me",
		internalToken:    "token",
		httpClient: &http.Client{
			Transport: roundTripFunc(func(req *http.Request) (*http.Response, error) {
				return &http.Response{
					StatusCode: http.StatusForbidden,
					Body:       io.NopCloser(strings.NewReader(`{"error":"forbidden"}`)),
					Header:     make(http.Header),
					Request:    req,
				}, nil
			}),
		},
		cacheTTL: time.Second,
		cache:    make(map[safeModeCacheKey]safeModeCacheEntry),
	}
	_, err := resolver.ResolveSafeMode(context.Background(), uuid.New(), "access-token", uuid.Nil)
	if err == nil {
		t.Fatalf("expected error for non-200 user-service status")
	}
}

func TestUserServiceSafeModeResolver_UsesProfileEndpointWhenInternalTokenMissing(t *testing.T) {
	t.Parallel()

	resolver := NewUserServiceSafeModeResolver("http://user-service:8080", "", time.Second, time.Second)
	if resolver == nil {
		t.Fatalf("expected resolver to be created")
	}
	resolver.httpClient = &http.Client{
		Transport: roundTripFunc(func(req *http.Request) (*http.Response, error) {
			if req.URL.Path != "/api/users/profile/me" {
				t.Fatalf("expected profile endpoint, got %s", req.URL.Path)
			}
			if req.Header.Get("Authorization") != "Bearer access-token" {
				t.Fatalf("expected bearer header to be propagated")
			}
			return &http.Response{
				StatusCode: http.StatusOK,
				Body:       io.NopCloser(strings.NewReader(`{"id":"` + uuid.New().String() + `","safeMode":false}`)),
				Header:     make(http.Header),
				Request:    req,
			}, nil
		}),
	}

	value, err := resolver.ResolveSafeMode(context.Background(), uuid.New(), "access-token", uuid.Nil)
	if err != nil {
		t.Fatalf("resolve error: %v", err)
	}
	if value {
		t.Fatalf("expected safe mode false from profile endpoint")
	}
}

func TestUserServiceSafeModeResolver_UsesProfileEndpointForSessionBoundToken(t *testing.T) {
	t.Parallel()

	resolver := NewUserServiceSafeModeResolver("http://user-service:8080", "internal-token", time.Second, time.Second)
	if resolver == nil {
		t.Fatalf("expected resolver to be created")
	}
	sessionID := uuid.New()
	resolver.httpClient = &http.Client{
		Transport: roundTripFunc(func(req *http.Request) (*http.Response, error) {
			if req.URL.Path != "/api/users/profile/me" {
				t.Fatalf("expected profile endpoint, got %s", req.URL.Path)
			}
			if req.Header.Get("Authorization") != "Bearer access-token" {
				t.Fatalf("expected bearer header to be propagated")
			}
			if req.Header.Get("X-Internal-Token") != "" {
				t.Fatalf("did not expect internal token header on profile endpoint")
			}
			return &http.Response{
				StatusCode: http.StatusOK,
				Body:       io.NopCloser(strings.NewReader(`{"id":"` + uuid.New().String() + `","safeMode":true}`)),
				Header:     make(http.Header),
				Request:    req,
			}, nil
		}),
	}

	value, err := resolver.ResolveSafeMode(context.Background(), uuid.New(), "access-token", sessionID)
	if err != nil {
		t.Fatalf("resolve error: %v", err)
	}
	if !value {
		t.Fatalf("expected safe mode true from profile endpoint")
	}
}

func TestUserServiceSafeModeResolver_ReturnsAccessRejectedForRevokedSession(t *testing.T) {
	t.Parallel()

	resolver := NewUserServiceSafeModeResolver("http://user-service:8080", "internal-token", time.Second, time.Second)
	if resolver == nil {
		t.Fatalf("expected resolver to be created")
	}
	resolver.httpClient = &http.Client{
		Transport: roundTripFunc(func(req *http.Request) (*http.Response, error) {
			return &http.Response{
				StatusCode: http.StatusUnauthorized,
				Body:       io.NopCloser(strings.NewReader(`{"error":"unauthorized"}`)),
				Header:     make(http.Header),
				Request:    req,
			}, nil
		}),
	}

	_, err := resolver.ResolveSafeMode(context.Background(), uuid.New(), "access-token", uuid.New())
	if !errors.Is(err, ErrUserServiceAccessRejected) {
		t.Fatalf("expected ErrUserServiceAccessRejected actual=%v", err)
	}
}

func TestDBSafeModeResolver_RefreshUserSafeModeUpdatesCache(t *testing.T) {
	t.Parallel()

	userID := uuid.New()
	resolver := &DBSafeModeResolver{
		cacheTTL: time.Second,
		cache:    make(map[uuid.UUID]dbSafeModeCacheEntry),
	}

	resolver.RefreshUserSafeMode(userID, true)

	value, ok := resolver.getCached(userID)
	if !ok {
		t.Fatalf("expected cached safe mode entry for user %s", userID)
	}
	if !value {
		t.Fatalf("expected cached safe mode true actual=false")
	}
}

type roundTripFunc func(req *http.Request) (*http.Response, error)

func (f roundTripFunc) RoundTrip(req *http.Request) (*http.Response, error) {
	if req.URL == nil {
		req.URL = &url.URL{}
	}
	return f(req)
}
