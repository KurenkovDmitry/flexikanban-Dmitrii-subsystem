package sync

import (
	"context"
	"database/sql"
	"fmt"
	"strings"

	"github.com/google/uuid"
)

// User represents the subset of fields we persist locally during synchronization.
type User struct {
	ID                            uuid.UUID
	Name                          string
	AvatarURL                     sql.NullString
	Email                         string
	Enabled                       bool
	Locked                        bool
	SafeMode                      bool
	TechnicalNewsletterSubscribed bool
}

// UserRepositoryPG stores user profiles in PostgreSQL.
type UserRepositoryPG struct {
	db *sql.DB
}

func NewUserRepository(db *sql.DB) *UserRepositoryPG {
	return &UserRepositoryPG{db: db}
}

func (r *UserRepositoryPG) UpsertUser(ctx context.Context, user User) error {
	if user.ID == uuid.Nil {
		return fmt.Errorf("user id is required")
	}
	email := strings.TrimSpace(user.Email)
	if email == "" {
		return fmt.Errorf("user %s email is empty", user.ID)
	}

	_, err := r.db.ExecContext(ctx, `
	        INSERT INTO users (
	            id,
	            name,
	            avatar_url,
	            email,
	            enabled,
	            locked,
	            safe_mode,
	            technical_newsletter_subscribed
	        )
	        VALUES ($1, $2, $3, $4, $5, $6, $7, $8)
	        ON CONFLICT (id) DO UPDATE
	        SET name = EXCLUDED.name,
	            avatar_url = EXCLUDED.avatar_url,
	            email = EXCLUDED.email,
	            enabled = EXCLUDED.enabled,
	            locked = EXCLUDED.locked,
	            safe_mode = EXCLUDED.safe_mode,
	            technical_newsletter_subscribed = EXCLUDED.technical_newsletter_subscribed
	    `,
		user.ID,
		user.Name,
		user.AvatarURL,
		email,
		user.Enabled,
		user.Locked,
		user.SafeMode,
		user.TechnicalNewsletterSubscribed,
	)
	if err != nil {
		return fmt.Errorf("upsert user: %w", err)
	}
	return nil
}
