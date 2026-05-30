package http

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"io"
	"mime/multipart"
	"net/http"
	"strconv"
	"strings"
	"time"
	"unicode"
	"unicode/utf8"

	"github.com/go-chi/chi/v5"
	"github.com/google/uuid"
	"moderation-service/internal/app"
	"moderation-service/internal/domain"
)

type Handler struct {
	svc                     *app.ModerationService
	maxTextBytes            int64
	maxFileBytes            int64
	adminKey                string
	adminPanelSigningSecret string
	userAuth                UserAuthenticator
}

func NewHandler(
	svc *app.ModerationService,
	maxTextBytes int64,
	maxFileBytes int64,
	adminKey string,
	adminPanelSigningSecret string,
	userAuth UserAuthenticator,
) *Handler {
	return &Handler{
		svc:                     svc,
		maxTextBytes:            maxTextBytes,
		maxFileBytes:            maxFileBytes,
		adminKey:                adminKey,
		adminPanelSigningSecret: strings.TrimSpace(adminPanelSigningSecret),
		userAuth:                userAuth,
	}
}

func (h *Handler) Router() chi.Router {
	r := chi.NewRouter()
	r.Get("/health", h.Health)
	r.Group(func(r chi.Router) {
		r.Use(h.UserAuthMiddleware)
		r.Post("/moderate/text", h.ModerateText)
		r.Post("/moderate/file", h.ModerateFile)
		r.Post("/reports/text", h.ReportText)
		r.Post("/reports/image", h.ReportImage)
	})
	r.Group(func(r chi.Router) {
		r.Use(h.AdminMiddleware)
		r.Get("/admin/lexicon", h.AdminListTerms)
		r.Post("/admin/lexicon", h.AdminAddTerm)
		r.Delete("/admin/lexicon/{normalized}", h.AdminDeleteTerm)
		r.Get("/admin/images", h.AdminListImages)
		r.Post("/admin/image", h.AdminAddImage)
		r.Delete("/admin/image/{hash}", h.AdminDeleteImage)
		r.Get("/admin/states", h.AdminListStates)
	})
	return r
}

type errorResponse struct {
	Error string `json:"error"`
}

type moderateTextRequest struct {
	Text   string  `json:"text"`
	UserID *string `json:"user_id,omitempty"`
}

type reportTermRequest struct {
	UserID string `json:"user_id"`
	Term   string `json:"term"`
}

type reportImageRequest struct {
	UserID string `json:"user_id"`
	Hash   string `json:"hash"`
}

type adminTermRequest struct {
	Term     string `json:"term"`
	Severity string `json:"severity"`
}

type adminImageRequest struct {
	Hash string `json:"hash"`
}

type reportResponse struct {
	Banned bool `json:"banned"`
	Count  int  `json:"count"`
}

type adminLexiconItem struct {
	Term       string `json:"term"`
	Normalized string `json:"normalized"`
	Severity   string `json:"severity"`
	Source     string `json:"source"`
}

type adminImageItem struct {
	Hash   string `json:"hash"`
	Source string `json:"source"`
}

type adminStateItem struct {
	SourceService string            `json:"source_service"`
	EntityType    string            `json:"entity_type"`
	EntityID      string            `json:"entity_id"`
	FieldName     string            `json:"field_name"`
	PayloadType   string            `json:"payload_type,omitempty"`
	RawText       string            `json:"raw_text"`
	ModeratedText string            `json:"moderated_text"`
	Clean         bool              `json:"clean"`
	Warnings      []string          `json:"warnings,omitempty"`
	ImageHash     string            `json:"image_hash,omitempty"`
	ImageStatus   string            `json:"image_status,omitempty"`
	NeedsBlur     bool              `json:"needs_blur,omitempty"`
	Metadata      map[string]string `json:"metadata,omitempty"`
	LexiconVer    int64             `json:"lexicon_version"`
	UpdatedAt     string            `json:"updated_at,omitempty"`
}

func (h *Handler) Health(w http.ResponseWriter, r *http.Request) {
	writeJSON(w, http.StatusOK, map[string]string{"status": "ok"})
}

func (h *Handler) ModerateText(w http.ResponseWriter, r *http.Request) {
	authUser, ok := authenticatedUserFromContext(r.Context())
	if !ok {
		writeError(w, http.StatusUnauthorized, domain.ErrUnauthorized.Error())
		return
	}
	var req moderateTextRequest
	if err := decodeJSON(w, r, h.maxTextBytes, &req); err != nil {
		writeErrorFrom(w, err)
		return
	}
	if strings.TrimSpace(req.Text) == "" {
		writeError(w, http.StatusBadRequest, domain.ErrMissingText.Error())
		return
	}
	if req.UserID != nil && strings.TrimSpace(*req.UserID) != "" {
		requestUserID, err := uuid.Parse(strings.TrimSpace(*req.UserID))
		if err != nil {
			writeError(w, http.StatusBadRequest, domain.ErrInvalidUserID.Error())
			return
		}
		if requestUserID != authUser.UserID {
			writeError(w, http.StatusForbidden, "token user does not match requested user")
			return
		}
	}
	result, err := h.svc.ModerateText(r.Context(), req.Text)
	if err != nil {
		writeErrorFrom(w, err)
		return
	}
	writeJSON(w, http.StatusOK, result)
}

func (h *Handler) ModerateFile(w http.ResponseWriter, r *http.Request) {
	r.Body = http.MaxBytesReader(w, r.Body, h.maxFileBytes)
	if err := r.ParseMultipartForm(h.maxFileBytes); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidMultipartData.Error())
		return
	}
	file, header, err := r.FormFile("file")
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrFileRequired.Error())
		return
	}
	defer file.Close()

	contentType := header.Header.Get("Content-Type")
	data, err := readFileLimited(file, h.maxFileBytes)
	if err != nil {
		writeErrorFrom(w, err)
		return
	}
	defer zeroBytes(data)
	if contentType == "" {
		contentType = http.DetectContentType(data)
	}

	if isTextContentType(contentType) || looksLikeText(data) {
		result, err := h.svc.ModerateText(r.Context(), string(data))
		if err != nil {
			writeErrorFrom(w, err)
			return
		}
		writeJSON(w, http.StatusOK, map[string]any{
			"type":     "text",
			"filename": header.Filename,
			"result":   result,
		})
		return
	}
	if isImageContentType(contentType) {
		sum := sha256.Sum256(data)
		res := h.svc.ModerateImageHash("sha256:" + hex.EncodeToString(sum[:]))

		hash, err := app.ComputeDHash(bytes.NewReader(data))
		if err == nil {
			dhashRes := h.svc.ModerateImage(hash)
			res = stricterImageResult(res, dhashRes)

			legacyHash, legacyErr := app.ComputeLegacyDHash(bytes.NewReader(data))
			if legacyErr == nil && legacyHash != hash {
				legacyRes := h.svc.ModerateImage(legacyHash)
				res = stricterImageResult(res, legacyRes)
			}
		}

		writeJSON(w, http.StatusOK, map[string]any{
			"type":     "image",
			"filename": header.Filename,
			"result":   res,
		})
		return
	}
	writeError(w, http.StatusUnsupportedMediaType, domain.ErrUnsupportedFile.Error())
}

func (h *Handler) ReportText(w http.ResponseWriter, r *http.Request) {
	authUser, ok := authenticatedUserFromContext(r.Context())
	if !ok {
		writeError(w, http.StatusUnauthorized, domain.ErrUnauthorized.Error())
		return
	}
	var req reportTermRequest
	if err := decodeJSON(w, r, h.maxTextBytes, &req); err != nil {
		writeErrorFrom(w, err)
		return
	}
	if strings.TrimSpace(req.Term) == "" {
		writeError(w, http.StatusBadRequest, domain.ErrMissingReportTerm.Error())
		return
	}
	userID, err := uuid.Parse(strings.TrimSpace(req.UserID))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidUserID.Error())
		return
	}
	if userID != authUser.UserID {
		writeError(w, http.StatusForbidden, "token user does not match requested user")
		return
	}
	banned, count, err := h.svc.ReportTerm(r.Context(), authUser.UserID, req.Term)
	if err != nil {
		writeErrorFrom(w, err)
		return
	}
	writeJSON(w, http.StatusOK, reportResponse{Banned: banned, Count: count})
}

func (h *Handler) ReportImage(w http.ResponseWriter, r *http.Request) {
	authUser, ok := authenticatedUserFromContext(r.Context())
	if !ok {
		writeError(w, http.StatusUnauthorized, domain.ErrUnauthorized.Error())
		return
	}
	var req reportImageRequest
	if err := decodeJSON(w, r, h.maxTextBytes, &req); err != nil {
		writeErrorFrom(w, err)
		return
	}
	if strings.TrimSpace(req.Hash) == "" {
		writeError(w, http.StatusBadRequest, domain.ErrMissingReportHash.Error())
		return
	}
	userID, err := uuid.Parse(strings.TrimSpace(req.UserID))
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidUserID.Error())
		return
	}
	if userID != authUser.UserID {
		writeError(w, http.StatusForbidden, "token user does not match requested user")
		return
	}
	banned, count, err := h.svc.ReportImage(r.Context(), authUser.UserID, req.Hash)
	if err != nil {
		writeErrorFrom(w, err)
		return
	}
	writeJSON(w, http.StatusOK, reportResponse{Banned: banned, Count: count})
}

func (h *Handler) AdminListTerms(w http.ResponseWriter, r *http.Request) {
	terms, err := h.svc.AdminListTerms(r.Context())
	if err != nil {
		writeErrorFrom(w, err)
		return
	}
	items := make([]adminLexiconItem, 0, len(terms))
	for _, term := range terms {
		items = append(items, adminLexiconItem{
			Term:       term.Term,
			Normalized: term.Normalized,
			Severity:   string(term.Severity),
			Source:     term.Source,
		})
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"terms": items,
		"total": len(items),
	})
}

func (h *Handler) AdminAddTerm(w http.ResponseWriter, r *http.Request) {
	var req adminTermRequest
	if err := decodeJSON(w, r, h.maxTextBytes, &req); err != nil {
		writeErrorFrom(w, err)
		return
	}
	if strings.TrimSpace(req.Term) == "" {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidTerm.Error())
		return
	}
	severity := domain.Severity(strings.ToLower(strings.TrimSpace(req.Severity)))
	if severity == "" {
		severity = domain.SeverityHard
	}
	if err := h.svc.AdminAddTerm(r.Context(), req.Term, severity); err != nil {
		writeErrorFrom(w, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]string{
		"status": "ok",
		"note":   "Lexicon updated. EOD recheck will revisit previously moderated fields at scheduled hour.",
	})
}

func (h *Handler) AdminDeleteTerm(w http.ResponseWriter, r *http.Request) {
	normalized := strings.TrimSpace(chi.URLParam(r, "normalized"))
	deleted, err := h.svc.AdminDeleteTerm(r.Context(), normalized)
	if err != nil {
		writeErrorFrom(w, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"deleted":    deleted,
		"normalized": normalized,
		"note":       "Lexicon updated. EOD recheck will revisit previously moderated fields at scheduled hour.",
	})
}

func (h *Handler) AdminListImages(w http.ResponseWriter, r *http.Request) {
	items, err := h.svc.AdminListImageHashes(r.Context())
	if err != nil {
		writeErrorFrom(w, err)
		return
	}
	payload := make([]adminImageItem, 0, len(items))
	for _, item := range items {
		payload = append(payload, adminImageItem{
			Hash:   item.Hash,
			Source: item.Source,
		})
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"images": payload,
		"total":  len(payload),
	})
}

func (h *Handler) AdminListStates(w http.ResponseWriter, r *http.Request) {
	limit := parseClampedInt(r.URL.Query().Get("limit"), 200, 1, 500)
	onlyBlurred := parseBoolWithDefault(r.URL.Query().Get("only_blurred"), true)
	states, err := h.svc.AdminListStates(r.Context(), limit, onlyBlurred)
	if err != nil {
		writeErrorFrom(w, err)
		return
	}

	items := make([]adminStateItem, 0, len(states))
	for _, state := range states {
		item := adminStateItem{
			SourceService: state.SourceService,
			EntityType:    state.EntityType,
			EntityID:      state.EntityID,
			FieldName:     state.FieldName,
			PayloadType:   state.PayloadType,
			RawText:       state.RawText,
			ModeratedText: state.ModeratedText,
			Clean:         state.Clean,
			Warnings:      state.Warnings,
			ImageHash:     state.ImageHash,
			ImageStatus:   state.ImageStatus,
			NeedsBlur:     state.NeedsBlur,
			Metadata:      state.Metadata,
			LexiconVer:    state.LexiconVer,
		}
		if !state.UpdatedAt.IsZero() {
			item.UpdatedAt = state.UpdatedAt.UTC().Format(time.RFC3339)
		}
		items = append(items, item)
	}

	writeJSON(w, http.StatusOK, map[string]any{
		"items":        items,
		"total":        len(items),
		"only_blurred": onlyBlurred,
		"limit":        limit,
	})
}

func (h *Handler) AdminAddImage(w http.ResponseWriter, r *http.Request) {
	contentType := strings.ToLower(strings.TrimSpace(r.Header.Get("Content-Type")))
	if strings.HasPrefix(contentType, "multipart/form-data") {
		h.adminAddImageFromFile(w, r)
		return
	}

	var req adminImageRequest
	if err := decodeJSON(w, r, h.maxTextBytes, &req); err != nil {
		writeErrorFrom(w, err)
		return
	}
	if strings.TrimSpace(req.Hash) == "" {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidHash.Error())
		return
	}
	if err := h.svc.AdminAddImageHash(r.Context(), req.Hash); err != nil {
		writeErrorFrom(w, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]string{
		"status": "ok",
		"note":   "Image dictionary updated. EOD recheck will revisit previously moderated image fields at scheduled hour.",
	})
}

func (h *Handler) adminAddImageFromFile(w http.ResponseWriter, r *http.Request) {
	r.Body = http.MaxBytesReader(w, r.Body, h.maxFileBytes)
	if err := r.ParseMultipartForm(h.maxFileBytes); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrInvalidMultipartData.Error())
		return
	}

	file, header, err := r.FormFile("file")
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrFileRequired.Error())
		return
	}
	defer file.Close()

	data, err := readFileLimited(file, h.maxFileBytes)
	if err != nil {
		writeErrorFrom(w, err)
		return
	}
	defer zeroBytes(data)

	contentType := header.Header.Get("Content-Type")
	if contentType == "" {
		contentType = http.DetectContentType(data)
	}
	if !isImageContentType(contentType) {
		writeError(w, http.StatusUnsupportedMediaType, domain.ErrUnsupportedFile.Error())
		return
	}

	hashes, err := h.svc.AdminAddImageFile(r.Context(), data)
	if err != nil {
		writeErrorFrom(w, err)
		return
	}

	writeJSON(w, http.StatusOK, map[string]any{
		"status":   "ok",
		"filename": header.Filename,
		"hashes":   hashes,
		"note":     "Image dictionary updated. EOD recheck will revisit previously moderated image fields at scheduled hour.",
	})
}

func (h *Handler) AdminDeleteImage(w http.ResponseWriter, r *http.Request) {
	hash := strings.TrimSpace(chi.URLParam(r, "hash"))
	deleted, err := h.svc.AdminDeleteImageHash(r.Context(), hash)
	if err != nil {
		writeErrorFrom(w, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"deleted": deleted,
		"hash":    hash,
		"note":    "Image dictionary updated. EOD recheck will revisit previously moderated image fields at scheduled hour.",
	})
}

func (h *Handler) AdminMiddleware(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if strings.TrimSpace(h.adminKey) == "" {
			writeError(w, http.StatusForbidden, domain.ErrAdminKeyRequired.Error())
			return
		}
		key := r.Header.Get("X-Admin-Key")
		if key == "" {
			key = strings.TrimSpace(r.URL.Query().Get("admin_key"))
		}
		if key == "" || key != h.adminKey {
			writeError(w, http.StatusForbidden, domain.ErrAdminKeyInvalid.Error())
			return
		}
		if ok := h.requireAdminPanelAttestation(w, r); !ok {
			return
		}
		next.ServeHTTP(w, r)
	})
}

func (h *Handler) UserAuthMiddleware(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if h.userAuth == nil {
			writeError(w, http.StatusServiceUnavailable, "user-service SSO is not configured")
			return
		}
		authUser, err := h.userAuth.Authenticate(r.Context(), r.Header.Get("Authorization"))
		if err != nil {
			var authErr *UserAuthError
			if errors.As(err, &authErr) {
				writeError(w, authErr.StatusCode, authErr.Error())
				return
			}
			writeError(w, http.StatusServiceUnavailable, "user-service SSO is unavailable")
			return
		}
		next.ServeHTTP(w, r.WithContext(withAuthenticatedUser(r.Context(), authUser)))
	})
}

type authenticatedUserContextKey struct{}

func withAuthenticatedUser(ctx context.Context, user *AuthenticatedUser) context.Context {
	return context.WithValue(ctx, authenticatedUserContextKey{}, user)
}

func authenticatedUserFromContext(ctx context.Context) (*AuthenticatedUser, bool) {
	user, ok := ctx.Value(authenticatedUserContextKey{}).(*AuthenticatedUser)
	return user, ok && user != nil
}

func decodeJSON(w http.ResponseWriter, r *http.Request, limit int64, dst any) error {
	r.Body = http.MaxBytesReader(w, r.Body, limit)
	dec := json.NewDecoder(r.Body)
	dec.DisallowUnknownFields()
	if err := dec.Decode(dst); err != nil {
		return domain.ErrInvalidJSON
	}
	if err := dec.Decode(&struct{}{}); err != io.EOF {
		return domain.ErrInvalidJSON
	}
	return nil
}

func writeJSON(w http.ResponseWriter, status int, payload any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(payload)
}

func writeError(w http.ResponseWriter, status int, message string) {
	writeJSON(w, status, errorResponse{Error: message})
}

func writeErrorFrom(w http.ResponseWriter, err error) {
	status, message := mapError(err)
	writeError(w, status, message)
}

func mapError(err error) (int, string) {
	switch {
	case errors.Is(err, domain.ErrInvalidInput):
		return http.StatusBadRequest, domain.ErrInvalidInput.Error()
	case errors.Is(err, domain.ErrInvalidJSON):
		return http.StatusBadRequest, domain.ErrInvalidJSON.Error()
	case errors.Is(err, domain.ErrInvalidUserID):
		return http.StatusBadRequest, domain.ErrInvalidUserID.Error()
	case errors.Is(err, domain.ErrInvalidTerm):
		return http.StatusBadRequest, domain.ErrInvalidTerm.Error()
	case errors.Is(err, domain.ErrInvalidHash):
		return http.StatusBadRequest, domain.ErrInvalidHash.Error()
	case errors.Is(err, domain.ErrMissingText):
		return http.StatusBadRequest, domain.ErrMissingText.Error()
	case errors.Is(err, domain.ErrMissingReportTerm):
		return http.StatusBadRequest, domain.ErrMissingReportTerm.Error()
	case errors.Is(err, domain.ErrMissingReportHash):
		return http.StatusBadRequest, domain.ErrMissingReportHash.Error()
	case errors.Is(err, domain.ErrInvalidMultipartData):
		return http.StatusBadRequest, domain.ErrInvalidMultipartData.Error()
	case errors.Is(err, domain.ErrFileRequired):
		return http.StatusBadRequest, domain.ErrFileRequired.Error()
	case errors.Is(err, domain.ErrInvalidFile):
		return http.StatusBadRequest, domain.ErrInvalidFile.Error()
	case errors.Is(err, domain.ErrUnsupported):
		return http.StatusUnsupportedMediaType, domain.ErrUnsupported.Error()
	case errors.Is(err, domain.ErrUnsupportedFile):
		return http.StatusUnsupportedMediaType, domain.ErrUnsupportedFile.Error()
	case errors.Is(err, domain.ErrTooLarge):
		return http.StatusRequestEntityTooLarge, domain.ErrTooLarge.Error()
	case errors.Is(err, domain.ErrUnauthorized):
		return http.StatusUnauthorized, domain.ErrUnauthorized.Error()
	case errors.Is(err, domain.ErrForbidden):
		return http.StatusForbidden, domain.ErrForbidden.Error()
	default:
		return http.StatusInternalServerError, domain.ErrInternal.Error()
	}
}

func readFileLimited(file multipart.File, limit int64) ([]byte, error) {
	if limit <= 0 {
		limit = 5_000_000
	}
	reader := io.LimitReader(file, limit+1)
	data, err := io.ReadAll(reader)
	if err != nil {
		return nil, err
	}
	if int64(len(data)) > limit {
		return nil, domain.ErrTooLarge
	}
	return data, nil
}

func zeroBytes(data []byte) {
	for i := range data {
		data[i] = 0
	}
}

func stricterImageResult(primary domain.ImageModerationResult, candidate domain.ImageModerationResult) domain.ImageModerationResult {
	primaryHash := primary.Hash
	primaryRank := imageStatusRank(primary.Status)
	candidateRank := imageStatusRank(candidate.Status)

	if candidateRank > primaryRank || (candidateRank == primaryRank && candidate.Similarity > primary.Similarity) {
		primary = candidate
		primary.Hash = primaryHash
	}
	return primary
}

func imageStatusRank(status domain.ImageStatus) int {
	switch status {
	case domain.ImageStatusBlocked:
		return 3
	case domain.ImageStatusWarning:
		return 2
	default:
		return 1
	}
}

func isTextContentType(contentType string) bool {
	if strings.HasPrefix(contentType, "text/") {
		return true
	}
	return contentType == "application/json" || contentType == "application/xml"
}

func isImageContentType(contentType string) bool {
	return strings.HasPrefix(contentType, "image/")
}

func looksLikeText(data []byte) bool {
	if len(data) == 0 {
		return true
	}
	if !utf8.Valid(data) {
		return false
	}
	printable := 0
	total := 0
	for _, r := range string(data) {
		total++
		if r == '\n' || r == '\r' || r == '\t' {
			printable++
			continue
		}
		if !unicode.IsControl(r) {
			printable++
		}
	}
	if total == 0 {
		return true
	}
	return float64(printable)/float64(total) > 0.85
}

func parseClampedInt(raw string, fallback int, min int, max int) int {
	value := fallback
	if trimmed := strings.TrimSpace(raw); trimmed != "" {
		if parsed, err := strconv.Atoi(trimmed); err == nil {
			value = parsed
		}
	}
	if value < min {
		value = min
	}
	if value > max {
		value = max
	}
	return value
}

func parseBoolWithDefault(raw string, fallback bool) bool {
	trimmed := strings.TrimSpace(strings.ToLower(raw))
	if trimmed == "" {
		return fallback
	}
	switch trimmed {
	case "1", "true", "yes", "on":
		return true
	case "0", "false", "no", "off":
		return false
	default:
		return fallback
	}
}
