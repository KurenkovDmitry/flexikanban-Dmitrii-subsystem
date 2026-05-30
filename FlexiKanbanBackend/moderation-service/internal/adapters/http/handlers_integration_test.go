package http

import (
	"bytes"
	"context"
	"crypto/hmac"
	"crypto/sha256"
	"encoding/json"
	"fmt"
	"image"
	"image/color"
	"image/png"
	"mime/multipart"
	"net/http"
	"net/http/httptest"
	"net/textproto"
	"strconv"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/google/uuid"
	"moderation-service/internal/app"
	"moderation-service/internal/domain"
)

const testAdminPanelSigningSecret = "test-admin-panel-signing-secret"
const testUserAccessToken = "access-token"

type inMemoryRepo struct {
	mu sync.Mutex

	terms       map[string]domain.LexiconTerm
	imageHashes map[string]domain.ImageHash

	termReports  map[string]map[string]struct{}
	imageReports map[string]map[string]struct{}

	states map[string]domain.ModerationState
	meta   map[string]string

	version    int64
	lastEODVer int64
}

func newInMemoryRepo() *inMemoryRepo {
	return &inMemoryRepo{
		terms:        make(map[string]domain.LexiconTerm),
		imageHashes:  make(map[string]domain.ImageHash),
		termReports:  make(map[string]map[string]struct{}),
		imageReports: make(map[string]map[string]struct{}),
		states:       make(map[string]domain.ModerationState),
		meta:         make(map[string]string),
	}
}

func (r *inMemoryRepo) LoadLexicon(context.Context) ([]domain.LexiconTerm, error) {
	r.mu.Lock()
	defer r.mu.Unlock()

	items := make([]domain.LexiconTerm, 0, len(r.terms))
	for _, item := range r.terms {
		items = append(items, item)
	}
	return items, nil
}

func (r *inMemoryRepo) LoadImageHashes(context.Context) ([]domain.ImageHash, error) {
	r.mu.Lock()
	defer r.mu.Unlock()

	items := make([]domain.ImageHash, 0, len(r.imageHashes))
	for _, item := range r.imageHashes {
		items = append(items, item)
	}
	return items, nil
}

func (r *inMemoryRepo) UpsertTerm(_ context.Context, term domain.LexiconTerm) error {
	r.mu.Lock()
	defer r.mu.Unlock()

	r.terms[strings.TrimSpace(term.Normalized)] = term
	r.version++
	return nil
}

func (r *inMemoryRepo) DeleteTerm(_ context.Context, normalized string) (bool, error) {
	r.mu.Lock()
	defer r.mu.Unlock()

	_, exists := r.terms[normalized]
	if exists {
		delete(r.terms, normalized)
		r.version++
	}
	return exists, nil
}

func (r *inMemoryRepo) RecordTermReport(_ context.Context, normalized string, userID uuid.UUID) (int, error) {
	r.mu.Lock()
	defer r.mu.Unlock()

	users := r.termReports[normalized]
	if users == nil {
		users = make(map[string]struct{})
		r.termReports[normalized] = users
	}
	users[userID.String()] = struct{}{}
	return len(users), nil
}

func (r *inMemoryRepo) UpsertImageHash(_ context.Context, hash domain.ImageHash) error {
	r.mu.Lock()
	defer r.mu.Unlock()

	r.imageHashes[strings.TrimSpace(hash.Hash)] = hash
	r.version++
	return nil
}

func (r *inMemoryRepo) DeleteImageHash(_ context.Context, hash string) (bool, error) {
	r.mu.Lock()
	defer r.mu.Unlock()

	hash = strings.TrimSpace(hash)
	_, exists := r.imageHashes[hash]
	if exists {
		delete(r.imageHashes, hash)
		r.version++
	}
	return exists, nil
}

func (r *inMemoryRepo) RecordImageReport(_ context.Context, hash string, userID uuid.UUID) (int, error) {
	r.mu.Lock()
	defer r.mu.Unlock()

	users := r.imageReports[hash]
	if users == nil {
		users = make(map[string]struct{})
		r.imageReports[hash] = users
	}
	users[userID.String()] = struct{}{}
	return len(users), nil
}

func (r *inMemoryRepo) CurrentPolicyVersion(context.Context) (int64, error) {
	r.mu.Lock()
	defer r.mu.Unlock()
	return r.version, nil
}

func (r *inMemoryRepo) UpsertModerationState(_ context.Context, state domain.ModerationState) error {
	r.mu.Lock()
	defer r.mu.Unlock()
	r.states[stateKey(state)] = state
	return nil
}

func (r *inMemoryRepo) ListModerationStates(context.Context) ([]domain.ModerationState, error) {
	r.mu.Lock()
	defer r.mu.Unlock()

	items := make([]domain.ModerationState, 0, len(r.states))
	for _, item := range r.states {
		items = append(items, item)
	}
	return items, nil
}

func (r *inMemoryRepo) GetMeta(_ context.Context, key string) (string, error) {
	r.mu.Lock()
	defer r.mu.Unlock()
	return r.meta[key], nil
}

func (r *inMemoryRepo) SetMeta(_ context.Context, key string, value string) error {
	r.mu.Lock()
	defer r.mu.Unlock()
	r.meta[key] = value
	return nil
}

func (r *inMemoryRepo) TryMarkEODVersion(_ context.Context, version int64) (bool, error) {
	r.mu.Lock()
	defer r.mu.Unlock()

	if r.lastEODVer == version {
		return false, nil
	}
	r.lastEODVer = version
	return true, nil
}

func stateKey(state domain.ModerationState) string {
	return state.SourceService + "|" + state.EntityType + "|" + state.EntityID + "|" + state.FieldName
}

func newIntegrationHandler(t *testing.T) *Handler {
	t.Helper()

	repo := newInMemoryRepo()
	svc, err := app.NewModerationService(context.Background(), repo, app.ModerationConfig{
		AutoBanThreshold:             3,
		HardSimilarityThreshold:      0.86,
		WarnSimilarityThreshold:      0.72,
		HardDeviationThreshold:       0.67,
		HardMaskedDeviationThreshold: 0.60,
		ImageBlockDistance:           8,
		ImageWarnDistance:            14,
	})
	if err != nil {
		t.Fatalf("input=service_init expected.error=nil actual.error=%v", err)
	}
	if err := svc.AdminAddTerm(context.Background(), "хуй", domain.SeverityHard); err != nil {
		t.Fatalf("input.term=%q expected.error=nil actual.error=%v", "хуй", err)
	}
	return NewHandler(
		svc,
		200_000,
		5_000_000,
		"test-admin-key",
		testAdminPanelSigningSecret,
		fakeUserAuthClient{},
	)
}

func setTestAdminPanelHeaders(req *http.Request) {
	timestamp := strconv.FormatInt(time.Now().Unix(), 10)
	email := "admin@example.com"
	role := "admin"
	payload := strings.Join([]string{"admin-panel", email, role, timestamp}, "\n")
	mac := hmac.New(sha256.New, []byte(testAdminPanelSigningSecret))
	_, _ = mac.Write([]byte(payload))

	req.Header.Set("X-Admin-Panel", "admin-panel")
	req.Header.Set("X-Admin-Panel-Email", email)
	req.Header.Set("X-Admin-Panel-Role", role)
	req.Header.Set("X-Admin-Panel-Timestamp", timestamp)
	req.Header.Set("X-Admin-Panel-Signature", fmt.Sprintf("%x", mac.Sum(nil)))
}

func setTestUserAuthHeader(req *http.Request) {
	req.Header.Set("Authorization", "Bearer "+testUserAccessToken)
}

type fakeUserAuthClient struct{}

func (fakeUserAuthClient) Authenticate(_ context.Context, authorization string) (*AuthenticatedUser, error) {
	token, err := extractBearerToken(authorization)
	if err != nil {
		return nil, err
	}
	if token != testUserAccessToken {
		return nil, &UserAuthError{StatusCode: http.StatusUnauthorized, Message: "bad token"}
	}
	return &AuthenticatedUser{
		UserID: uuid.MustParse("11111111-1111-1111-1111-111111111111"),
		Email:  "user@example.com",
		Roles:  []string{"ROLE_USER"},
	}, nil
}

func TestTextModerationEndpoint_JSONTextRequest(t *testing.T) {
	t.Parallel()

	handler := newIntegrationHandler(t)
	router := handler.Router()

	req := httptest.NewRequest(http.MethodPost, "/moderate/text", strings.NewReader(`{"text":"хуйня"}`))
	req.Header.Set("Content-Type", "application/json")
	setTestUserAuthHeader(req)
	rec := httptest.NewRecorder()
	router.ServeHTTP(rec, req)

	if rec.Code != http.StatusOK {
		t.Fatalf("input.text=%q expected.status=%d actual.status=%d actual.body=%q", "хуйня", http.StatusOK, rec.Code, rec.Body.String())
	}

	var response domain.ModerationResult
	if err := json.Unmarshal(rec.Body.Bytes(), &response); err != nil {
		t.Fatalf("input.response_body=%q expected.valid_json=true actual.error=%v", rec.Body.String(), err)
	}
	if response.Clean {
		t.Fatalf("input.text=%q expected.clean=false actual.clean=true actual.moderated_text=%q", "хуйня", response.Text)
	}
	if response.Text == "хуйня" {
		t.Fatalf("input.text=%q expected.text_changed=true actual.text_changed=false actual.moderated_text=%q", "хуйня", response.Text)
	}
}

func TestFileModerationEndpoint_TextMultipartRequest(t *testing.T) {
	t.Parallel()

	handler := newIntegrationHandler(t)
	router := handler.Router()

	body, contentType := makeMultipartBody(t, "file", "payload.txt", "text/plain; charset=utf-8", []byte("хуйня"))
	req := httptest.NewRequest(http.MethodPost, "/moderate/file", body)
	req.Header.Set("Content-Type", contentType)
	setTestUserAuthHeader(req)
	rec := httptest.NewRecorder()
	router.ServeHTTP(rec, req)

	if rec.Code != http.StatusOK {
		t.Fatalf("input.file=%q expected.status=%d actual.status=%d actual.body=%q", "payload.txt", http.StatusOK, rec.Code, rec.Body.String())
	}

	var response struct {
		Type     string                  `json:"type"`
		Filename string                  `json:"filename"`
		Result   domain.ModerationResult `json:"result"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &response); err != nil {
		t.Fatalf("input.response_body=%q expected.valid_json=true actual.error=%v", rec.Body.String(), err)
	}
	if response.Type != "text" {
		t.Fatalf("input.file=%q expected.type=%q actual.type=%q", "payload.txt", "text", response.Type)
	}
	if response.Result.Clean {
		t.Fatalf("input.file_text=%q expected.clean=false actual.clean=true actual.moderated_text=%q", "хуйня", response.Result.Text)
	}
}

func TestFileModerationEndpoint_ImageMultipartRequestBlocked(t *testing.T) {
	t.Parallel()

	handler := newIntegrationHandler(t)
	router := handler.Router()

	imageData := encodeTestPNG(t, buildIntegrationTestImage())
	hash, err := app.ComputeDHash(bytes.NewReader(imageData))
	if err != nil {
		t.Fatalf("input=synthetic_image expected.error=nil actual.error=%v", err)
	}
	if err := handler.svc.AdminAddImageHash(context.Background(), fmt.Sprintf("%016x", hash)); err != nil {
		t.Fatalf("input.image_hash=%016x expected.error=nil actual.error=%v", hash, err)
	}

	body, contentType := makeMultipartBody(t, "file", "image.png", "image/png", imageData)
	req := httptest.NewRequest(http.MethodPost, "/moderate/file", body)
	req.Header.Set("Content-Type", contentType)
	setTestUserAuthHeader(req)
	rec := httptest.NewRecorder()
	router.ServeHTTP(rec, req)

	if rec.Code != http.StatusOK {
		t.Fatalf("input.file=%q expected.status=%d actual.status=%d actual.body=%q", "image.png", http.StatusOK, rec.Code, rec.Body.String())
	}

	var response struct {
		Type     string                       `json:"type"`
		Filename string                       `json:"filename"`
		Result   domain.ImageModerationResult `json:"result"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &response); err != nil {
		t.Fatalf("input.response_body=%q expected.valid_json=true actual.error=%v", rec.Body.String(), err)
	}
	if response.Type != "image" {
		t.Fatalf("input.file=%q expected.type=%q actual.type=%q", "image.png", "image", response.Type)
	}
	if response.Result.Status != domain.ImageStatusBlocked {
		t.Fatalf(
			"input.file=%q expected.image_status=%q actual.image_status=%q actual.hash=%q actual.similarity=%.4f",
			"image.png",
			domain.ImageStatusBlocked,
			response.Result.Status,
			response.Result.Hash,
			response.Result.Similarity,
		)
	}
}

func TestFileModerationEndpoint_UnsupportedBinaryRequest(t *testing.T) {
	t.Parallel()

	handler := newIntegrationHandler(t)
	router := handler.Router()

	body, contentType := makeMultipartBody(t, "file", "payload.bin", "application/octet-stream", []byte{0xff, 0x00, 0xfe, 0x10})
	req := httptest.NewRequest(http.MethodPost, "/moderate/file", body)
	req.Header.Set("Content-Type", contentType)
	setTestUserAuthHeader(req)
	rec := httptest.NewRecorder()
	router.ServeHTTP(rec, req)

	if rec.Code != http.StatusUnsupportedMediaType {
		t.Fatalf(
			"input.file=%q expected.status=%d actual.status=%d actual.body=%q",
			"payload.bin",
			http.StatusUnsupportedMediaType,
			rec.Code,
			rec.Body.String(),
		)
	}
}

func TestAdminAddImageEndpoint_JSONHashRequest(t *testing.T) {
	t.Parallel()

	handler := newIntegrationHandler(t)
	router := handler.Router()

	req := httptest.NewRequest(http.MethodPost, "/admin/image", strings.NewReader(`{"hash":"dhash:0123456789abcdef"}`))
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("X-Admin-Key", "test-admin-key")
	setTestAdminPanelHeaders(req)
	rec := httptest.NewRecorder()
	router.ServeHTTP(rec, req)

	if rec.Code != http.StatusOK {
		t.Fatalf("input.hash=%q expected.status=%d actual.status=%d actual.body=%q", "dhash:0123456789abcdef", http.StatusOK, rec.Code, rec.Body.String())
	}

	items, err := handler.svc.AdminListImageHashes(context.Background())
	if err != nil {
		t.Fatalf("input=list_image_hashes expected.error=nil actual.error=%v", err)
	}
	if len(items) != 1 || items[0].Hash != "dhash:0123456789abcdef" {
		t.Fatalf("input.saved_hashes expected.one_hash=%q actual.items=%+v", "dhash:0123456789abcdef", items)
	}
}

func TestUserEndpointRequiresSSO(t *testing.T) {
	t.Parallel()

	handler := newIntegrationHandler(t)
	router := handler.Router()

	req := httptest.NewRequest(http.MethodPost, "/moderate/text", strings.NewReader(`{"text":"plain text"}`))
	req.Header.Set("Content-Type", "application/json")
	rec := httptest.NewRecorder()
	router.ServeHTTP(rec, req)

	if rec.Code != http.StatusUnauthorized {
		t.Fatalf("input=missing_bearer expected.status=%d actual.status=%d actual.body=%q", http.StatusUnauthorized, rec.Code, rec.Body.String())
	}
}

func TestReportTextRejectsForeignUser(t *testing.T) {
	t.Parallel()

	handler := newIntegrationHandler(t)
	router := handler.Router()

	req := httptest.NewRequest(
		http.MethodPost,
		"/reports/text",
		strings.NewReader(`{"user_id":"22222222-2222-2222-2222-222222222222","term":"spam"}`),
	)
	req.Header.Set("Content-Type", "application/json")
	setTestUserAuthHeader(req)
	rec := httptest.NewRecorder()
	router.ServeHTTP(rec, req)

	if rec.Code != http.StatusForbidden {
		t.Fatalf("input=foreign_user_id expected.status=%d actual.status=%d actual.body=%q", http.StatusForbidden, rec.Code, rec.Body.String())
	}
}

func TestAdminEndpointRequiresAdminPanelAttestation(t *testing.T) {
	t.Parallel()

	handler := newIntegrationHandler(t)
	router := handler.Router()

	req := httptest.NewRequest(http.MethodGet, "/admin/images", nil)
	req.Header.Set("X-Admin-Key", "test-admin-key")
	rec := httptest.NewRecorder()
	router.ServeHTTP(rec, req)

	if rec.Code != http.StatusForbidden {
		t.Fatalf("input=missing_attestation expected.status=%d actual.status=%d actual.body=%q", http.StatusForbidden, rec.Code, rec.Body.String())
	}
}

func TestAdminAddImageEndpoint_ImageMultipartRequest(t *testing.T) {
	t.Parallel()

	handler := newIntegrationHandler(t)
	router := handler.Router()

	imageData := encodeTestPNG(t, buildIntegrationTestImage())
	body, contentType := makeMultipartBody(t, "file", "blocked.png", "image/png", imageData)
	req := httptest.NewRequest(http.MethodPost, "/admin/image", body)
	req.Header.Set("Content-Type", contentType)
	req.Header.Set("X-Admin-Key", "test-admin-key")
	setTestAdminPanelHeaders(req)
	rec := httptest.NewRecorder()
	router.ServeHTTP(rec, req)

	if rec.Code != http.StatusOK {
		t.Fatalf("input.file=%q expected.status=%d actual.status=%d actual.body=%q", "blocked.png", http.StatusOK, rec.Code, rec.Body.String())
	}

	var response struct {
		Status   string   `json:"status"`
		Filename string   `json:"filename"`
		Hashes   []string `json:"hashes"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &response); err != nil {
		t.Fatalf("input.response_body=%q expected.valid_json=true actual.error=%v", rec.Body.String(), err)
	}
	if response.Status != "ok" {
		t.Fatalf("input.file=%q expected.status_field=%q actual.status_field=%q", "blocked.png", "ok", response.Status)
	}
	if response.Filename != "blocked.png" {
		t.Fatalf("input.file=%q expected.filename=%q actual.filename=%q", "blocked.png", "blocked.png", response.Filename)
	}
	if len(response.Hashes) < 2 {
		t.Fatalf("input.file=%q expected.hashes_count>=2 actual.hashes=%v", "blocked.png", response.Hashes)
	}

	items, err := handler.svc.AdminListImageHashes(context.Background())
	if err != nil {
		t.Fatalf("input=list_image_hashes expected.error=nil actual.error=%v", err)
	}
	if len(items) < 2 {
		t.Fatalf("input.saved_hashes expected.count>=2 actual.items=%+v", items)
	}
}

func makeMultipartBody(t *testing.T, fieldName string, filename string, contentType string, payload []byte) (*bytes.Buffer, string) {
	t.Helper()

	body := &bytes.Buffer{}
	writer := multipart.NewWriter(body)
	header := make(textproto.MIMEHeader)
	header.Set("Content-Disposition", fmt.Sprintf(`form-data; name="%s"; filename="%s"`, fieldName, filename))
	header.Set("Content-Type", contentType)

	part, err := writer.CreatePart(header)
	if err != nil {
		t.Fatalf("input.multipart expected.error=nil actual.error=%v", err)
	}
	if _, err := part.Write(payload); err != nil {
		t.Fatalf("input.multipart_payload_size=%d expected.error=nil actual.error=%v", len(payload), err)
	}
	if err := writer.Close(); err != nil {
		t.Fatalf("input.multipart_close expected.error=nil actual.error=%v", err)
	}
	return body, writer.FormDataContentType()
}

func buildIntegrationTestImage() image.Image {
	const size = 128
	img := image.NewRGBA(image.Rect(0, 0, size, size))
	for y := 0; y < size; y++ {
		for x := 0; x < size; x++ {
			base := uint8((x*3 + y*5) % 255)
			img.Set(x, y, color.RGBA{R: base, G: base / 2, B: 200 - base/3, A: 255})
		}
	}
	for y := 32; y < 96; y++ {
		for x := 40; x < 88; x++ {
			img.Set(x, y, color.RGBA{R: 225, G: 55, B: 55, A: 255})
		}
	}
	return img
}

func encodeTestPNG(t *testing.T, img image.Image) []byte {
	t.Helper()
	var buf bytes.Buffer
	if err := png.Encode(&buf, img); err != nil {
		t.Fatalf("input=image expected.error=nil actual.error=%v", err)
	}
	return buf.Bytes()
}
