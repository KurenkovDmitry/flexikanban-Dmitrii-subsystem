package domain

import (
	"time"

	"github.com/google/uuid"
)

type Invitation struct {
	InviteeID    uuid.UUID
	InviterID    uuid.UUID
	ProjectID    uuid.UUID
	AccessRights map[string]interface{}
	IsActive     bool
}

type InvitationToken struct {
	ID               uuid.UUID
	InviteeID        uuid.UUID
	InviterID        uuid.UUID
	ProjectID        uuid.UUID
	TargetProjectIDs []uuid.UUID
	Token            string
	ConfirmedAt      *time.Time
	CreatedAt        time.Time
	ExpiresAt        time.Time
}

func (t InvitationToken) ScopeProjectIDs() []uuid.UUID {
	if len(t.TargetProjectIDs) > 0 {
		out := make([]uuid.UUID, 0, len(t.TargetProjectIDs))
		seen := make(map[uuid.UUID]struct{}, len(t.TargetProjectIDs))
		for _, id := range t.TargetProjectIDs {
			if id == uuid.Nil {
				continue
			}
			if _, ok := seen[id]; ok {
				continue
			}
			seen[id] = struct{}{}
			out = append(out, id)
		}
		if len(out) > 0 {
			return out
		}
	}
	if t.ProjectID == uuid.Nil {
		return nil
	}
	return []uuid.UUID{t.ProjectID}
}
