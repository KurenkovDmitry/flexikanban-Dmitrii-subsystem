package sync

import (
	"context"
	"database/sql"
	"fmt"
	"log"
	"strings"

	syncpb "project-service-main/internal/sync/pb"

	"github.com/google/uuid"
)

// AckProducer defines minimal interface for Kafka producer we need.
type AckProducer interface {
	ProduceAsync(context.Context, *syncpb.Ack, func(error)) error
}

// UserRepository describes storage used during synchronization.
type UserRepository interface {
	UpsertUser(ctx context.Context, user User) error
}

// UserSyncHandler copies user data from Kafka into the local database and sends acknowledgements back.
type UserSyncHandler struct {
	repo        UserRepository
	ackProducer AckProducer
}

func NewUserSyncHandler(repo UserRepository, ackProducer AckProducer) *UserSyncHandler {
	return &UserSyncHandler{repo: repo, ackProducer: ackProducer}
}

func (h *UserSyncHandler) HandleMessage(ctx context.Context, key []byte, user *syncpb.User) error {
	eventID := strings.TrimSpace(string(key))
	status := syncpb.AckStatus_ACK_STATUS_SUCCESS
	var err error

	if user == nil {
		err = fmt.Errorf("empty user payload")
		status = syncpb.AckStatus_ACK_STATUS_FAILED
	} else {
		var modelUser User
		modelUser, err = convertUser(user)
		if err != nil {
			status = syncpb.AckStatus_ACK_STATUS_FAILED
		} else if upsertErr := h.repo.UpsertUser(ctx, modelUser); upsertErr != nil {
			err = upsertErr
			status = syncpb.AckStatus_ACK_STATUS_FAILED
		}
	}

	if eventID != "" && h.ackProducer != nil {
		ack := &syncpb.Ack{EventId: eventID, Status: status}
		if ackErr := h.ackProducer.ProduceAsync(ctx, ack, func(asyncErr error) {
			if asyncErr != nil {
				log.Printf("user-sync ack error for event %s: %v", eventID, asyncErr)
			}
		}); ackErr != nil {
			log.Printf("user-sync ack enqueue error for event %s: %v", eventID, ackErr)
		}
	} else if eventID == "" {
		log.Printf("user-sync message received without event id")
	}

	if err != nil {
		return fmt.Errorf("handle user sync: %w", err)
	}
	return nil
}

func convertUser(user *syncpb.User) (User, error) {
	if user == nil {
		return User{}, fmt.Errorf("user is nil")
	}
	id := strings.TrimSpace(user.GetId())
	if id == "" {
		return User{}, fmt.Errorf("user id is empty")
	}
	parsedID, err := uuid.Parse(id)
	if err != nil {
		return User{}, fmt.Errorf("invalid user id: %w", err)
	}

	avatar := sql.NullString{}
	if val := strings.TrimSpace(user.GetAvatarUrl()); val != "" {
		avatar = sql.NullString{String: val, Valid: true}
	}

	return User{
		ID:                            parsedID,
		Name:                          strings.TrimSpace(user.GetName()),
		AvatarURL:                     avatar,
		Email:                         strings.TrimSpace(user.GetEmail()),
		Enabled:                       user.GetEnabled(),
		Locked:                        user.GetLocked(),
		SafeMode:                      user.GetSafeMode(),
		TechnicalNewsletterSubscribed: user.GetTechnicalNewsletterSubscribed(),
	}, nil
}
