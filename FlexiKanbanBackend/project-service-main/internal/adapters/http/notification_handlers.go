package http

import (
	"net/http"
	"strconv"
	"strings"
	"time"

	"project-service-main/internal/domain"
)

type listNotificationCandidatesResponse struct {
	GeneratedAt time.Time                       `json:"generated_at"`
	WindowHours int                             `json:"window_hours"`
	PastHours   int                             `json:"past_hours"`
	Candidates  []*domain.NotificationCandidate `json:"candidates"`
}

// ListNotificationCandidates godoc
// @Summary List notification candidates (internal)
// @Description Returns user-task reminder candidates for notification-service polling, already filtered by locally synced technical newsletter eligibility.
// @Tags internal
// @Produce json
// @Param window_hours query int false "Future window in hours (default 24, max 168)"
// @Param past_hours query int false "Lookback window in hours (default 24, max 168)"
// @Success 200 {object} listNotificationCandidatesResponse
// @Failure 403 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/internal/notifications/candidates [get]
func (h *ProjectHandler) ListNotificationCandidates(w http.ResponseWriter, r *http.Request) {
	if h.notificationInternalToken == "" || strings.TrimSpace(r.Header.Get("X-Internal-Token")) != h.notificationInternalToken {
		writeError(w, http.StatusForbidden, domain.ErrForbidden.Error())
		return
	}
	if h.nc == nil {
		writeError(w, http.StatusInternalServerError, domain.ErrInternal.Error())
		return
	}

	windowHours := parseBoundedIntQuery(r, "window_hours", 24, 1, 168)
	pastHours := parseBoundedIntQuery(r, "past_hours", 24, 0, 168)

	candidates, err := h.nc.ListCandidates(r.Context(), windowHours, pastHours)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}

	writeJSON(w, http.StatusOK, listNotificationCandidatesResponse{
		GeneratedAt: time.Now().UTC(),
		WindowHours: windowHours,
		PastHours:   pastHours,
		Candidates:  candidates,
	})
}

func parseBoundedIntQuery(r *http.Request, key string, fallback int, min int, max int) int {
	if r == nil || r.URL == nil {
		return fallback
	}
	raw := strings.TrimSpace(r.URL.Query().Get(key))
	if raw == "" {
		return fallback
	}
	value, err := strconv.Atoi(raw)
	if err != nil {
		return fallback
	}
	if value < min {
		return min
	}
	if value > max {
		return max
	}
	return value
}
