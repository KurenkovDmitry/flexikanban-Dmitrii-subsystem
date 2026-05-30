package app

import (
	"errors"
	"project-service-main/internal/domain"
	"strings"
	"testing"
	"time"
)

func TestExternalNormalizeEmail(t *testing.T) {
	t.Parallel()

	value, err := normalizeEmail(" User.Name+tag@example.com ")
	if err != nil {
		t.Fatalf("input.email expected.error=nil actual.error=%v", err)
	}
	if value != "user.name+tag@example.com" {
		t.Fatalf("expected.normalized=user.name+tag@example.com actual=%s", value)
	}

	if _, err := normalizeEmail(" "); !errors.Is(err, domain.ErrInvalidInput) {
		t.Fatalf("input.blank expected=ErrInvalidInput actual.error=%v", err)
	}
	if _, err := normalizeEmail("broken-email"); !errors.Is(err, domain.ErrInvalidInput) {
		t.Fatalf("input.invalid expected=ErrInvalidInput actual.error=%v", err)
	}
}

func TestExternalGenerateToken(t *testing.T) {
	t.Parallel()

	token, err := generateToken(16)
	if err != nil {
		t.Fatalf("input.size=16 expected.error=nil actual.error=%v", err)
	}
	if strings.TrimSpace(token) == "" {
		t.Fatalf("expected.non-empty token")
	}

	if _, err := generateToken(0); !errors.Is(err, domain.ErrInvalidInput) {
		t.Fatalf("input.size=0 expected=ErrInvalidInput actual.error=%v", err)
	}
}

func TestExternalBuildInviteLinkAndBody(t *testing.T) {
	t.Parallel()

	link := buildInviteLink("https://app.local/invite", "token123")
	if link != "https://app.local/invite?token=token123" {
		t.Fatalf("expected.link with token query actual=%s", link)
	}

	linkWithQuery := buildInviteLink("https://app.local/invite?from=email", "token123")
	if linkWithQuery != "https://app.local/invite?from=email&token=token123" {
		t.Fatalf("expected.link append ampersand actual=%s", linkWithQuery)
	}

	expires := time.Date(2026, 3, 5, 10, 0, 0, 0, time.UTC)
	body := buildInviteEmailBody("Project A", link, "token123", expires)
	if !strings.Contains(body, "Project A") {
		t.Fatalf("expected.body contains project title")
	}
	if !strings.Contains(body, "Confirm invitation") {
		t.Fatalf("expected.body contains confirm invitation button text")
	}
	if !strings.Contains(body, "If the button does not work") {
		t.Fatalf("expected.body contains manual full-link note")
	}
	if !strings.Contains(body, link) {
		t.Fatalf("expected.body contains invite link")
	}
	if !strings.Contains(body, "token123") {
		t.Fatalf("expected.body contains token")
	}
}
