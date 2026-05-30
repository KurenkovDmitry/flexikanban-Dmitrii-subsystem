package sync

import (
	"context"
	"database/sql"
	"errors"
	"testing"

	syncpb "project-service-main/internal/sync/pb"
)

type userRepositoryMock struct {
	lastUser User
	calls    int
	err      error
}

func (m *userRepositoryMock) UpsertUser(_ context.Context, user User) error {
	m.lastUser = user
	m.calls++
	return m.err
}

type ackProducerMock struct {
	lastAck     *syncpb.Ack
	calls       int
	callbackErr error
}

func (m *ackProducerMock) ProduceAsync(_ context.Context, ack *syncpb.Ack, onResult func(error)) error {
	m.calls++
	if ack != nil {
		copyAck := *ack
		m.lastAck = &copyAck
	}
	if onResult != nil {
		onResult(m.callbackErr)
	}
	return nil
}

func TestHandleMessageUpsertsUserAndSchedulesSuccessAck(t *testing.T) {
	repo := &userRepositoryMock{}
	ackProducer := &ackProducerMock{}
	handler := NewUserSyncHandler(repo, ackProducer)

	err := handler.HandleMessage(context.Background(), []byte("evt-1"), &syncpb.User{
		Id:                            "cab724b0-bee2-4bd6-aafd-ca74e25d0220",
		Name:                          "dmitrii321111",
		AvatarUrl:                     "/avatars/cab724b0-bee2-4bd6-aafd-ca74e25d0220/avatar.jpg",
		Email:                         "test@example.com",
		Enabled:                       true,
		Locked:                        false,
		SafeMode:                      true,
		TechnicalNewsletterSubscribed: true,
	})
	if err != nil {
		t.Fatal(err)
	}
	if repo.calls != 1 {
		t.Fatalf("expected one upsert, got %d", repo.calls)
	}
	if repo.lastUser.Email != "test@example.com" {
		t.Fatalf("unexpected email: %s", repo.lastUser.Email)
	}
	if !repo.lastUser.AvatarURL.Valid || repo.lastUser.AvatarURL.String != "/avatars/cab724b0-bee2-4bd6-aafd-ca74e25d0220/avatar.jpg" {
		t.Fatalf("unexpected avatar url: %+v", repo.lastUser.AvatarURL)
	}
	if !repo.lastUser.SafeMode {
		t.Fatal("expected safe_mode=true")
	}
	if !repo.lastUser.Enabled {
		t.Fatal("expected enabled=true")
	}
	if repo.lastUser.Locked {
		t.Fatal("expected locked=false")
	}
	if !repo.lastUser.TechnicalNewsletterSubscribed {
		t.Fatal("expected technical_newsletter_subscribed=true")
	}
	if ackProducer.calls != 1 {
		t.Fatalf("expected one async ack, got %d", ackProducer.calls)
	}
	if ackProducer.lastAck == nil {
		t.Fatal("expected ack payload")
	}
	if ackProducer.lastAck.GetEventId() != "evt-1" {
		t.Fatalf("unexpected ack event id: %s", ackProducer.lastAck.GetEventId())
	}
	if ackProducer.lastAck.GetStatus() != syncpb.AckStatus_ACK_STATUS_SUCCESS {
		t.Fatalf("unexpected ack status: %s", ackProducer.lastAck.GetStatus())
	}
}

func TestHandleMessageReturnsErrorAndSchedulesFailedAck(t *testing.T) {
	repo := &userRepositoryMock{err: errors.New("db down")}
	ackProducer := &ackProducerMock{}
	handler := NewUserSyncHandler(repo, ackProducer)

	err := handler.HandleMessage(context.Background(), []byte("evt-2"), &syncpb.User{
		Id:                            "cab724b0-bee2-4bd6-aafd-ca74e25d0220",
		Name:                          "dmitrii321111",
		Email:                         "test@example.com",
		SafeMode:                      false,
		TechnicalNewsletterSubscribed: false,
	})
	if err == nil {
		t.Fatal("expected handler error")
	}
	if ackProducer.lastAck == nil {
		t.Fatal("expected ack payload")
	}
	if ackProducer.lastAck.GetStatus() != syncpb.AckStatus_ACK_STATUS_FAILED {
		t.Fatalf("unexpected ack status: %s", ackProducer.lastAck.GetStatus())
	}
}

func TestConvertUserTrimsOptionalAvatar(t *testing.T) {
	user, err := convertUser(&syncpb.User{
		Id:                            "cab724b0-bee2-4bd6-aafd-ca74e25d0220",
		Name:                          "name",
		AvatarUrl:                     "   ",
		Email:                         "test@example.com",
		Enabled:                       true,
		TechnicalNewsletterSubscribed: true,
	})
	if err != nil {
		t.Fatal(err)
	}
	if user.AvatarURL != (sql.NullString{}) {
		t.Fatalf("expected empty avatar, got %+v", user.AvatarURL)
	}
	if !user.Enabled {
		t.Fatal("expected enabled=true")
	}
	if !user.TechnicalNewsletterSubscribed {
		t.Fatal("expected technical_newsletter_subscribed=true")
	}
}
