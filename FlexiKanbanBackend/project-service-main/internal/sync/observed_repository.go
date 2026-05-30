package sync

import (
	"context"
	"database/sql"
	"errors"

	"github.com/google/uuid"
)

type SafeModeLookup func(context.Context, uuid.UUID) (bool, bool, error)

type SafeModeCacheUpdater interface {
	RefreshUserSafeMode(userID uuid.UUID, safeMode bool)
}

type SafeModeChangeNotifier interface {
	NotifySafeModeChanged(userID uuid.UUID, safeMode bool)
}

type UserSyncMetrics interface {
	ObserveUserSync(outcome string, safeModeChanged bool)
}

type ObservedUserRepository struct {
	next         UserRepository
	lookup       SafeModeLookup
	cacheUpdater SafeModeCacheUpdater
	notifier     SafeModeChangeNotifier
	metrics      UserSyncMetrics
}

func NewObservedUserRepository(next UserRepository, lookup SafeModeLookup, cacheUpdater SafeModeCacheUpdater, notifier SafeModeChangeNotifier, metrics ...UserSyncMetrics) UserRepository {
	if next == nil {
		return nil
	}
	var observer UserSyncMetrics
	if len(metrics) > 0 {
		observer = metrics[0]
	}
	return &ObservedUserRepository{
		next:         next,
		lookup:       lookup,
		cacheUpdater: cacheUpdater,
		notifier:     notifier,
		metrics:      observer,
	}
}

func (r *ObservedUserRepository) UpsertUser(ctx context.Context, user User) error {
	if r == nil || r.next == nil {
		return nil
	}

	prevSafeMode, existed, err := r.lookupPreviousSafeMode(ctx, user.ID)
	if err != nil {
		r.observe("lookup_error", false)
		return err
	}

	if err := r.next.UpsertUser(ctx, user); err != nil {
		r.observe("upsert_error", false)
		return err
	}

	if r.cacheUpdater != nil {
		r.cacheUpdater.RefreshUserSafeMode(user.ID, user.SafeMode)
	}
	changed := existed && prevSafeMode != user.SafeMode
	if r.notifier != nil && changed {
		r.notifier.NotifySafeModeChanged(user.ID, user.SafeMode)
	}
	r.observe("success", changed)

	return nil
}

func (r *ObservedUserRepository) lookupPreviousSafeMode(ctx context.Context, userID uuid.UUID) (bool, bool, error) {
	if r.lookup == nil || userID == uuid.Nil {
		return false, false, nil
	}
	return r.lookup(ctx, userID)
}

func LookupStoredSafeMode(ctx context.Context, db *sql.DB, userID uuid.UUID) (bool, bool, error) {
	if db == nil || userID == uuid.Nil {
		return false, false, nil
	}

	var safeMode bool
	err := db.QueryRowContext(ctx, `SELECT safe_mode FROM users WHERE id = $1`, userID).Scan(&safeMode)
	if err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return false, false, nil
		}
		return false, false, err
	}
	return safeMode, true, nil
}

func (r *ObservedUserRepository) observe(outcome string, safeModeChanged bool) {
	if r == nil || r.metrics == nil {
		return
	}
	r.metrics.ObserveUserSync(outcome, safeModeChanged)
}
