package http

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"sync"
	"time"

	"github.com/google/uuid"
)

type dbSafeModeCacheEntry struct {
	value     bool
	expiresAt time.Time
}

// DBSafeModeResolver resolves safe mode from project-service local users table.
type DBSafeModeResolver struct {
	db       *sql.DB
	cacheTTL time.Duration

	mu    sync.RWMutex
	cache map[uuid.UUID]dbSafeModeCacheEntry
}

// NewDBSafeModeResolver creates resolver, returns nil when db is nil.
func NewDBSafeModeResolver(db *sql.DB, cacheTTL time.Duration) *DBSafeModeResolver {
	if db == nil {
		return nil
	}
	if cacheTTL <= 0 {
		cacheTTL = 5 * time.Second
	}
	return &DBSafeModeResolver{
		db:       db,
		cacheTTL: cacheTTL,
		cache:    make(map[uuid.UUID]dbSafeModeCacheEntry),
	}
}

func (r *DBSafeModeResolver) ResolveSafeMode(ctx context.Context, userID uuid.UUID, _ string, _ uuid.UUID) (bool, error) {
	if r == nil {
		return false, fmt.Errorf("safe mode resolver is nil")
	}
	if userID == uuid.Nil {
		return false, fmt.Errorf("user id is empty")
	}
	if cached, ok := r.getCached(userID); ok {
		return cached, nil
	}

	var safeMode bool
	err := r.db.QueryRowContext(ctx, `SELECT safe_mode FROM users WHERE id = $1`, userID).Scan(&safeMode)
	if err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return false, fmt.Errorf("user %s is not synchronized", userID)
		}
		return false, fmt.Errorf("select safe_mode by user id: %w", err)
	}

	r.setCached(userID, safeMode)
	return safeMode, nil
}

func (r *DBSafeModeResolver) RefreshUserSafeMode(userID uuid.UUID, safeMode bool) {
	if r == nil || userID == uuid.Nil {
		return
	}
	r.setCached(userID, safeMode)
}

func (r *DBSafeModeResolver) getCached(userID uuid.UUID) (bool, bool) {
	now := time.Now()
	r.mu.RLock()
	entry, ok := r.cache[userID]
	r.mu.RUnlock()
	if !ok || now.After(entry.expiresAt) {
		if ok {
			r.mu.Lock()
			delete(r.cache, userID)
			r.mu.Unlock()
		}
		return false, false
	}
	return entry.value, true
}

func (r *DBSafeModeResolver) setCached(userID uuid.UUID, value bool) {
	r.mu.Lock()
	r.cache[userID] = dbSafeModeCacheEntry{
		value:     value,
		expiresAt: time.Now().Add(r.cacheTTL),
	}
	r.mu.Unlock()
}
