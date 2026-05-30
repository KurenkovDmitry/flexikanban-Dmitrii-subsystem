package sync

import (
	"context"
	"database/sql"
	"fmt"
	"os"
	"strings"

	"github.com/google/uuid"
)

const (
	defaultMockUserID    = "00000000-0000-0000-0000-000000000001"
	defaultMockUserName  = "Standalone User"
	defaultMockUserEmail = "standalone@example.local"
)

// LoadMockUser builds a mock user profile from env values (with defaults).
func LoadMockUser() (User, error) {
	idRaw := strings.TrimSpace(os.Getenv("USER_SYNC_MOCK_ID"))
	if idRaw == "" {
		idRaw = defaultMockUserID
	}
	id, err := uuid.Parse(idRaw)
	if err != nil {
		return User{}, fmt.Errorf("mock user id invalid: %w", err)
	}

	name := strings.TrimSpace(os.Getenv("USER_SYNC_MOCK_NAME"))
	if name == "" {
		name = defaultMockUserName
	}
	email := strings.TrimSpace(os.Getenv("USER_SYNC_MOCK_EMAIL"))
	if email == "" {
		email = defaultMockUserEmail
	}

	var avatar sql.NullString
	if val := strings.TrimSpace(os.Getenv("USER_SYNC_MOCK_AVATAR_URL")); val != "" {
		avatar = sql.NullString{String: val, Valid: true}
	}

	return User{
		ID:                            id,
		Name:                          name,
		Email:                         email,
		AvatarURL:                     avatar,
		Enabled:                       true,
		Locked:                        false,
		TechnicalNewsletterSubscribed: true,
	}, nil
}

// SeedMockUser persists a mock user into the repository (used in mock mode).
func SeedMockUser(ctx context.Context, repo UserRepository) error {
	if repo == nil {
		return nil
	}
	user, err := LoadMockUser()
	if err != nil {
		return err
	}
	return repo.UpsertUser(ctx, user)
}
