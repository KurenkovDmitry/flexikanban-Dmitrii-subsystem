package ports

import (
	"context"
	"time"

	"github.com/google/uuid"
	"project-service-main/internal/domain"
)

type InvitationRepository interface {
	UpsertInvitation(ctx context.Context, inviteeID uuid.UUID, inviterID uuid.UUID, projectID uuid.UUID, accessRights map[string]interface{}) error
	CreateToken(ctx context.Context, token *domain.InvitationToken) error
	DeleteTokens(ctx context.Context, inviteeID uuid.UUID, inviterID uuid.UUID, projectID uuid.UUID) error
	GetTokenByValue(ctx context.Context, token string) (*domain.InvitationToken, error)
	ConfirmInvitation(ctx context.Context, token string, inviteeID uuid.UUID, confirmedAt time.Time) (*domain.InvitationToken, error)
}
