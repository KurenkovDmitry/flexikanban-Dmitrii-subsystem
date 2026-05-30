package sync

import (
	"context"
	"errors"
	"testing"

	"github.com/google/uuid"
)

func TestObservedUserRepositoryNotifiesOnSafeModeChange(t *testing.T) {
	t.Parallel()

	userID := uuid.New()
	var notifiedUserID uuid.UUID
	var notifiedSafeMode bool
	var refreshedUserID uuid.UUID
	var refreshedSafeMode bool

	repo := NewObservedUserRepository(
		userRepositoryFunc(func(context.Context, User) error { return nil }),
		func(context.Context, uuid.UUID) (bool, bool, error) { return false, true, nil },
		safeModeCacheUpdaterFunc(func(id uuid.UUID, safeMode bool) {
			refreshedUserID = id
			refreshedSafeMode = safeMode
		}),
		safeModeChangeNotifierFunc(func(id uuid.UUID, safeMode bool) {
			notifiedUserID = id
			notifiedSafeMode = safeMode
		}),
	)

	err := repo.UpsertUser(context.Background(), User{ID: userID, SafeMode: true, Email: "user@example.com"})
	if err != nil {
		t.Fatalf("upsert user: %v", err)
	}

	if notifiedUserID != userID || !notifiedSafeMode {
		t.Fatalf("expected safe mode change notification for %s actual.user=%s actual.safeMode=%t", userID, notifiedUserID, notifiedSafeMode)
	}
	if refreshedUserID != userID || !refreshedSafeMode {
		t.Fatalf("expected cache refresh for %s actual.user=%s actual.safeMode=%t", userID, refreshedUserID, refreshedSafeMode)
	}
}

func TestObservedUserRepositorySkipsNotifyWhenSafeModeUnchanged(t *testing.T) {
	t.Parallel()

	var notified bool
	var refreshed bool
	repo := NewObservedUserRepository(
		userRepositoryFunc(func(context.Context, User) error { return nil }),
		func(context.Context, uuid.UUID) (bool, bool, error) { return true, true, nil },
		safeModeCacheUpdaterFunc(func(uuid.UUID, bool) { refreshed = true }),
		safeModeChangeNotifierFunc(func(uuid.UUID, bool) { notified = true }),
	)

	err := repo.UpsertUser(context.Background(), User{ID: uuid.New(), SafeMode: true, Email: "user@example.com"})
	if err != nil {
		t.Fatalf("upsert user: %v", err)
	}
	if notified {
		t.Fatalf("did not expect notification when safe mode did not change")
	}
	if !refreshed {
		t.Fatalf("expected cache refresh even when safe mode did not change")
	}
}

func TestObservedUserRepositoryReturnsLookupError(t *testing.T) {
	t.Parallel()

	expectedErr := errors.New("lookup failed")
	repo := NewObservedUserRepository(
		userRepositoryFunc(func(context.Context, User) error { return nil }),
		func(context.Context, uuid.UUID) (bool, bool, error) { return false, false, expectedErr },
		nil,
		nil,
	)

	err := repo.UpsertUser(context.Background(), User{ID: uuid.New(), SafeMode: true, Email: "user@example.com"})
	if !errors.Is(err, expectedErr) {
		t.Fatalf("expected lookup error %v actual %v", expectedErr, err)
	}
}

type userRepositoryFunc func(context.Context, User) error

func (f userRepositoryFunc) UpsertUser(ctx context.Context, user User) error {
	return f(ctx, user)
}

type safeModeCacheUpdaterFunc func(uuid.UUID, bool)

func (f safeModeCacheUpdaterFunc) RefreshUserSafeMode(userID uuid.UUID, safeMode bool) {
	f(userID, safeMode)
}

type safeModeChangeNotifierFunc func(uuid.UUID, bool)

func (f safeModeChangeNotifierFunc) NotifySafeModeChanged(userID uuid.UUID, safeMode bool) {
	f(userID, safeMode)
}
