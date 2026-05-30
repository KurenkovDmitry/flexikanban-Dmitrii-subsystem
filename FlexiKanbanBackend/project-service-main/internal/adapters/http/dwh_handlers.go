package http

import (
	"encoding/json"
	"io"
	"net/http"
	"strings"

	"github.com/go-chi/chi/v5"
	"project-service-main/internal/app"
	"project-service-main/internal/domain"
)

// GetDWHInsights godoc
// @Summary Get DWH project insights
// @Description Returns server-side DWH analytics, workflow coverage and quality hints for the project
// @Tags projects
// @Accept json
// @Produce json
// @Param id path string true "Project ID"
// @Success 200 {object} DWHInsightsResponse
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/dwh/insights [get]
func (h *ProjectHandler) GetDWHInsights(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	userID, err := parseUserIDRequest(r, "")
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	if h == nil || h.dwh == nil {
		writeError(w, http.StatusInternalServerError, domain.ErrInternal.Error())
		return
	}

	insight, err := h.dwh.GetInsights(r.Context(), projectID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	writeJSON(w, http.StatusOK, DWHInsightsResponse{Insight: insight})
}

// ListDWHQualityHints godoc
// @Summary List DWH quality hints
// @Description Returns server-side DWH quality hints for the project
// @Tags projects
// @Accept json
// @Produce json
// @Param id path string true "Project ID"
// @Success 200 {object} ListDWHQualityHintsResponse
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/dwh/quality-hints [get]
func (h *ProjectHandler) ListDWHQualityHints(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	userID, err := parseUserIDRequest(r, "")
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	if h == nil || h.dwh == nil {
		writeError(w, http.StatusInternalServerError, domain.ErrInternal.Error())
		return
	}

	hints, err := h.dwh.ListQualityHints(r.Context(), projectID, userID)
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	writeJSON(w, http.StatusOK, ListDWHQualityHintsResponse{Hints: hints, Total: len(hints)})
}

// BootstrapDWHWorkflow godoc
// @Summary Bootstrap DWH workflow
// @Description Creates or completes a standard DWH workflow using project boards and columns
// @Tags projects
// @Accept json
// @Produce json
// @Param id path string true "Project ID"
// @Param request body DWHBootstrapRequest false "Bootstrap options"
// @Success 200 {object} DWHBootstrapResponse
// @Failure 400 {object} errorResponse
// @Failure 404 {object} errorResponse
// @Failure 409 {object} errorResponse
// @Failure 500 {object} errorResponse
// @Router /projects/{id}/dwh/bootstrap [post]
func (h *ProjectHandler) BootstrapDWHWorkflow(w http.ResponseWriter, r *http.Request) {
	projectID, err := parseUUIDParam(chi.URLParam(r, "id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidProjectID.Error())
		return
	}
	userID, err := parseUserIDRequest(r, "")
	if err != nil {
		writeUserIDError(w, err)
		return
	}
	if h == nil || h.dwh == nil {
		writeError(w, http.StatusInternalServerError, domain.ErrInternal.Error())
		return
	}

	req, err := decodeOptionalDWHBootstrapRequest(r)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidJSON.Error())
		return
	}

	result, err := h.dwh.BootstrapWorkflow(r.Context(), app.DWHBootstrapInput{
		ProjectID: projectID,
		UserID:    userID,
		Force:     req.Force,
	})
	if err != nil {
		status, message := mapError(err)
		writeError(w, status, message)
		return
	}
	writeJSON(w, http.StatusOK, DWHBootstrapResponse{Result: result})
}

func decodeOptionalDWHBootstrapRequest(r *http.Request) (DWHBootstrapRequest, error) {
	req := DWHBootstrapRequest{}
	if r == nil || r.Body == nil {
		return req, nil
	}
	body, err := io.ReadAll(io.LimitReader(r.Body, maxRequestBodyBytes))
	if err != nil {
		return req, err
	}
	if len(strings.TrimSpace(string(body))) == 0 {
		return req, nil
	}
	if err := json.Unmarshal(body, &req); err != nil {
		return DWHBootstrapRequest{}, err
	}
	return req, nil
}
