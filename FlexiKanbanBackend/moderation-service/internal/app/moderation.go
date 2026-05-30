package app

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"errors"
	"math"
	"math/bits"
	mathrand "math/rand"
	"sort"
	"strings"
	"sync"
	"time"
	"unicode"
	"unicode/utf8"

	"github.com/google/uuid"
	"moderation-service/internal/domain"
)

type Repository interface {
	LoadLexicon(ctx context.Context) ([]domain.LexiconTerm, error)
	LoadImageHashes(ctx context.Context) ([]domain.ImageHash, error)
	UpsertTerm(ctx context.Context, term domain.LexiconTerm) error
	DeleteTerm(ctx context.Context, normalized string) (bool, error)
	RecordTermReport(ctx context.Context, normalized string, userID uuid.UUID) (int, error)
	UpsertImageHash(ctx context.Context, hash domain.ImageHash) error
	DeleteImageHash(ctx context.Context, hash string) (bool, error)
	RecordImageReport(ctx context.Context, hash string, userID uuid.UUID) (int, error)
	CurrentPolicyVersion(ctx context.Context) (int64, error)
	UpsertModerationState(ctx context.Context, state domain.ModerationState) error
	ListModerationStates(ctx context.Context) ([]domain.ModerationState, error)
	GetMeta(ctx context.Context, key string) (string, error)
	SetMeta(ctx context.Context, key string, value string) error
	TryMarkEODVersion(ctx context.Context, version int64) (bool, error)
}

type ModerationConfig struct {
	AutoBanThreshold             int
	HardSimilarityThreshold      float64
	WarnSimilarityThreshold      float64
	HardDeviationThreshold       float64
	HardMaskedDeviationThreshold float64
	ImageBlockDistance           int
	ImageWarnDistance            int
}

type ModerationService struct {
	repo     Repository
	cfg      ModerationConfig
	lexicon  *lexiconCache
	images   *imageCache
	seedOnce sync.Once
}

type imageCache struct {
	mu          sync.RWMutex
	dhashes     []uint64
	exactHashes map[string]struct{}
}

func newImageCache() *imageCache {
	return &imageCache{}
}

func (c *imageCache) replace(dhashes []uint64, exactHashes map[string]struct{}) {
	c.mu.Lock()
	defer c.mu.Unlock()
	c.dhashes = dhashes
	c.exactHashes = exactHashes
}

func (c *imageCache) listDHashes() []uint64 {
	c.mu.RLock()
	defer c.mu.RUnlock()
	out := make([]uint64, len(c.dhashes))
	copy(out, c.dhashes)
	return out
}

func (c *imageCache) hasExact(hash string) bool {
	c.mu.RLock()
	defer c.mu.RUnlock()
	if len(c.exactHashes) == 0 {
		return false
	}
	_, ok := c.exactHashes[hash]
	return ok
}

func NewModerationService(ctx context.Context, repo Repository, cfg ModerationConfig) (*ModerationService, error) {
	if repo == nil {
		return nil, domain.ErrInvalidInput
	}
	if cfg.AutoBanThreshold <= 0 {
		cfg.AutoBanThreshold = 3
	}
	if cfg.HardSimilarityThreshold <= 0 {
		cfg.HardSimilarityThreshold = 0.86
	}
	if cfg.WarnSimilarityThreshold <= 0 {
		cfg.WarnSimilarityThreshold = 0.72
	}
	if cfg.HardDeviationThreshold <= 0 {
		cfg.HardDeviationThreshold = 0.67
	}
	if cfg.HardMaskedDeviationThreshold <= 0 {
		cfg.HardMaskedDeviationThreshold = 0.60
	}
	if cfg.ImageBlockDistance <= 0 {
		cfg.ImageBlockDistance = 8
	}
	if cfg.ImageWarnDistance <= 0 {
		cfg.ImageWarnDistance = 14
	}

	svc := &ModerationService{
		repo:    repo,
		cfg:     cfg,
		lexicon: newLexiconCache(),
		images:  newImageCache(),
	}
	if err := svc.seedBuiltin(ctx); err != nil {
		return nil, err
	}
	if err := svc.reloadLexicon(ctx); err != nil {
		return nil, err
	}
	if err := svc.reloadImages(ctx); err != nil {
		return nil, err
	}
	return svc, nil
}

func (s *ModerationService) seedBuiltin(ctx context.Context) error {
	var err error
	s.seedOnce.Do(func() {
		for _, term := range builtinHardTerms {
			norm := normalizeWord(term)
			if norm == "" {
				continue
			}
			err = s.repo.UpsertTerm(ctx, domain.LexiconTerm{Term: term, Normalized: norm, Severity: domain.SeverityHard, Source: "builtin"})
			if err != nil {
				return
			}
		}
		for _, term := range builtinSoftTerms {
			norm := normalizeWord(term)
			if norm == "" {
				continue
			}
			err = s.repo.UpsertTerm(ctx, domain.LexiconTerm{Term: term, Normalized: norm, Severity: domain.SeveritySoft, Source: "builtin"})
			if err != nil {
				return
			}
		}
	})
	return err
}

func (s *ModerationService) reloadLexicon(ctx context.Context) error {
	terms, err := s.repo.LoadLexicon(ctx)
	if err != nil {
		return err
	}
	s.lexicon.replaceTerms(terms, allowTerms)
	return nil
}

func (s *ModerationService) reloadImages(ctx context.Context) error {
	items, err := s.repo.LoadImageHashes(ctx)
	if err != nil {
		return err
	}
	var dhashes []uint64
	exactHashes := make(map[string]struct{})
	for _, item := range items {
		if parsed, ok := parseImageHash(item.Hash); ok {
			switch parsed.Kind {
			case imageHashKindDHash:
				dhashes = append(dhashes, parsed.DHash)
			case imageHashKindExact:
				exactHashes[parsed.Value] = struct{}{}
			}
		}
	}
	s.images.replace(dhashes, exactHashes)
	return nil
}

type wordToken struct {
	Text            string
	Norm            string
	Start           int
	End             int
	HasMaskBoundary bool
}

type classification struct {
	Kind       domain.SegmentKind
	Confidence float64
	Reasons    []string
	Notice     *string
}

func (s *ModerationService) ModerateText(ctx context.Context, text string) (*domain.ModerationResult, error) {
	if strings.TrimSpace(text) == "" {
		return nil, domain.ErrMissingText
	}
	words := tokenizeWords(text)
	if len(words) == 0 {
		return &domain.ModerationResult{Clean: true, Text: text, Segments: []domain.ModerationSegment{{Kind: domain.SegmentClean, Text: text, Start: 0, End: len(text)}}}, nil
	}

	classes := make([]classification, len(words))
	for i := range words {
		classes[i] = s.classifyWord(words, i)
	}
	s.applyObfuscatedHardMatches(words, classes)

	segments, output := buildSegments(text, words, classes)
	clean := true
	var warnings []string
	for _, seg := range segments {
		if seg.Kind != domain.SegmentClean {
			clean = false
			if seg.Kind == domain.SegmentWarning {
				warnings = appendIfMissing(warnings, "possible offensive language detected; warning segments require consent")
			}
		}
	}

	return &domain.ModerationResult{
		Clean:    clean,
		Text:     output,
		Segments: segments,
		Warnings: warnings,
	}, nil
}

func (s *ModerationService) ReportTerm(ctx context.Context, userID uuid.UUID, term string) (bool, int, error) {
	norm := normalizeWord(term)
	if norm == "" {
		return false, 0, domain.ErrInvalidTerm
	}
	count, err := s.repo.RecordTermReport(ctx, norm, userID)
	if err != nil {
		return false, 0, err
	}
	if count >= s.cfg.AutoBanThreshold {
		entry := domain.LexiconTerm{Term: term, Normalized: norm, Severity: domain.SeverityHard, Source: "auto"}
		if err := s.repo.UpsertTerm(ctx, entry); err != nil {
			return false, count, err
		}
		if err := s.reloadLexicon(ctx); err != nil {
			return false, count, err
		}
		return true, count, nil
	}
	return false, count, nil
}

func (s *ModerationService) ReportImage(ctx context.Context, userID uuid.UUID, hash string) (bool, int, error) {
	canonicalHash, ok := canonicalizeImageHash(hash)
	if !ok {
		return false, 0, domain.ErrInvalidHash
	}
	count, err := s.repo.RecordImageReport(ctx, canonicalHash, userID)
	if err != nil {
		return false, 0, err
	}
	if count >= s.cfg.AutoBanThreshold {
		entry := domain.ImageHash{Hash: canonicalHash, Source: "auto"}
		if err := s.repo.UpsertImageHash(ctx, entry); err != nil {
			return false, count, err
		}
		if err := s.reloadImages(ctx); err != nil {
			return false, count, err
		}
		return true, count, nil
	}
	return false, count, nil
}

func (s *ModerationService) AdminAddTerm(ctx context.Context, term string, severity domain.Severity) error {
	norm := normalizeWord(term)
	if norm == "" {
		return domain.ErrInvalidTerm
	}
	if severity != domain.SeverityHard && severity != domain.SeveritySoft {
		return domain.ErrInvalidInput
	}
	if err := s.repo.UpsertTerm(ctx, domain.LexiconTerm{Term: term, Normalized: norm, Severity: severity, Source: "admin"}); err != nil {
		return err
	}
	return s.reloadLexicon(ctx)
}

func (s *ModerationService) AdminAddImageHash(ctx context.Context, hash string) error {
	canonicalHash, ok := canonicalizeImageHash(hash)
	if !ok {
		return domain.ErrInvalidHash
	}
	if err := s.repo.UpsertImageHash(ctx, domain.ImageHash{Hash: canonicalHash, Source: "admin"}); err != nil {
		return err
	}
	return s.reloadImages(ctx)
}

func (s *ModerationService) AdminAddImageFile(ctx context.Context, data []byte) ([]string, error) {
	if len(data) == 0 {
		return nil, domain.ErrInvalidFile
	}

	dhash, err := ComputeDHash(bytes.NewReader(data))
	if err != nil {
		return nil, domain.ErrInvalidFile
	}

	sum := sha256.Sum256(data)
	hashes := []string{
		imageHashKindExact + ":" + hex.EncodeToString(sum[:]),
		encodeDHash(dhash),
	}

	if legacyHash, legacyErr := ComputeLegacyDHash(bytes.NewReader(data)); legacyErr == nil && legacyHash != dhash {
		hashes = append(hashes, encodeDHash(legacyHash))
	}

	uniqueHashes := uniqueStrings(hashes)
	for _, hash := range uniqueHashes {
		if err := s.repo.UpsertImageHash(ctx, domain.ImageHash{Hash: hash, Source: "admin"}); err != nil {
			return nil, err
		}
	}
	if err := s.reloadImages(ctx); err != nil {
		return nil, err
	}
	return uniqueHashes, nil
}

func (s *ModerationService) AdminListTerms(ctx context.Context) ([]domain.LexiconTerm, error) {
	terms, err := s.repo.LoadLexicon(ctx)
	if err != nil {
		return nil, err
	}
	sort.Slice(terms, func(i, j int) bool {
		if terms[i].Severity != terms[j].Severity {
			return terms[i].Severity < terms[j].Severity
		}
		return terms[i].Normalized < terms[j].Normalized
	})
	return terms, nil
}

func (s *ModerationService) AdminListImageHashes(ctx context.Context) ([]domain.ImageHash, error) {
	items, err := s.repo.LoadImageHashes(ctx)
	if err != nil {
		return nil, err
	}
	sort.Slice(items, func(i, j int) bool {
		return items[i].Hash < items[j].Hash
	})
	return items, nil
}

func (s *ModerationService) AdminDeleteTerm(ctx context.Context, normalized string) (bool, error) {
	norm := normalizeWord(normalized)
	if norm == "" {
		return false, domain.ErrInvalidTerm
	}
	deleted, err := s.repo.DeleteTerm(ctx, norm)
	if err != nil {
		return false, err
	}
	if !deleted {
		return false, nil
	}
	if err := s.reloadLexicon(ctx); err != nil {
		return false, err
	}
	return true, nil
}

func (s *ModerationService) AdminDeleteImageHash(ctx context.Context, hash string) (bool, error) {
	canonicalHash, ok := canonicalizeImageHash(hash)
	if !ok {
		return false, domain.ErrInvalidHash
	}
	deleted, err := s.repo.DeleteImageHash(ctx, canonicalHash)
	if err != nil {
		return false, err
	}
	if !deleted {
		return false, nil
	}
	if err := s.reloadImages(ctx); err != nil {
		return false, err
	}
	return true, nil
}

func (s *ModerationService) AdminListStates(ctx context.Context, limit int, onlyBlurred bool) ([]domain.ModerationState, error) {
	states, err := s.repo.ListModerationStates(ctx)
	if err != nil {
		return nil, err
	}

	filtered := make([]domain.ModerationState, 0, len(states))
	for _, state := range states {
		if onlyBlurred && !stateWasBlurred(state) {
			continue
		}
		filtered = append(filtered, state)
	}

	sort.Slice(filtered, func(i, j int) bool {
		return filtered[i].UpdatedAt.After(filtered[j].UpdatedAt)
	})
	if limit > 0 && len(filtered) > limit {
		filtered = filtered[:limit]
	}
	return filtered, nil
}

func (s *ModerationService) ModerateImageHash(hash string) domain.ImageModerationResult {
	parsed, ok := parseImageHash(hash)
	if !ok {
		return domain.ImageModerationResult{Status: domain.ImageStatusClean, Hash: strings.TrimSpace(hash)}
	}
	switch parsed.Kind {
	case imageHashKindExact:
		if s.images.hasExact(parsed.Value) {
			return domain.ImageModerationResult{
				Status:  domain.ImageStatusBlocked,
				Hash:    parsed.Value,
				Warning: "image matches banned content",
			}
		}
		return domain.ImageModerationResult{Status: domain.ImageStatusClean, Hash: parsed.Value}
	case imageHashKindDHash:
		return s.ModerateImage(parsed.DHash)
	default:
		return domain.ImageModerationResult{Status: domain.ImageStatusClean, Hash: parsed.Value}
	}
}

func (s *ModerationService) ModerateImage(hash uint64) domain.ImageModerationResult {
	banned := s.images.listDHashes()
	encoded := encodeDHash(hash)
	if len(banned) == 0 {
		return domain.ImageModerationResult{Status: domain.ImageStatusClean, Hash: encoded}
	}
	minDist := 64
	for _, known := range banned {
		dist := bits.OnesCount64(hash ^ known)
		if dist < minDist {
			minDist = dist
		}
		if minDist == 0 {
			break
		}
	}
	if minDist <= s.cfg.ImageBlockDistance {
		return domain.ImageModerationResult{
			Status:     domain.ImageStatusBlocked,
			Hash:       encoded,
			Similarity: hashSimilarity(minDist),
			Warning:    "image matches banned content",
		}
	}
	if minDist <= s.cfg.ImageWarnDistance {
		return domain.ImageModerationResult{
			Status:     domain.ImageStatusWarning,
			Hash:       encoded,
			Similarity: hashSimilarity(minDist),
			Warning:    "image may contain inappropriate content",
		}
	}
	return domain.ImageModerationResult{Status: domain.ImageStatusClean, Hash: encoded}
}

func (s *ModerationService) classifyWord(words []wordToken, idx int) classification {
	current := words[idx]
	if current.Norm == "" {
		return classification{Kind: domain.SegmentClean}
	}
	if s.lexicon.isAllowed(current.Norm) {
		return classification{Kind: domain.SegmentClean}
	}

	if s.lexicon.hasHard(current.Norm) || matchesStem(current.Norm, hardStems) {
		return classification{Kind: domain.SegmentCensored, Confidence: 1.0, Reasons: []string{"hard_lexicon"}}
	}
	if score := s.lexicon.hardDeviationSimilarity(current.Norm); score > 0 {
		threshold := s.cfg.HardDeviationThreshold
		reason := "hard_deviation"
		if current.HasMaskBoundary {
			threshold = s.cfg.HardMaskedDeviationThreshold
			reason = "hard_deviation_masked"
		}
		if score >= threshold {
			return classification{Kind: domain.SegmentCensored, Confidence: score, Reasons: []string{reason}}
		}
	}

	baseScore := 0.0
	var reasons []string
	if s.lexicon.hasSoft(current.Norm) || matchesStem(current.Norm, softStems) {
		baseScore = math.Max(baseScore, 0.55)
		reasons = append(reasons, "soft_lexicon")
	}

	simHard := s.lexicon.similarityToHard(current.Norm)
	if simHard >= s.cfg.WarnSimilarityThreshold {
		baseScore = math.Max(baseScore, simHard)
		reasons = append(reasons, "embedding_similarity_hard")
	}
	simSoft := s.lexicon.similarityToSoft(current.Norm)
	if simSoft >= s.cfg.WarnSimilarityThreshold {
		baseScore = math.Max(baseScore, simSoft*0.9)
		reasons = append(reasons, "embedding_similarity_soft")
	}

	contextScore := contextBoost(words, idx)
	score := clamp(baseScore+contextScore, 0, 1)

	if isInsult(current.Norm) {
		if contextHasPronoun(words, idx) {
			score = math.Max(score, 0.7)
			reasons = appendIfMissing(reasons, "targeted_insult")
		}
	}

	if score >= s.cfg.HardSimilarityThreshold {
		return classification{Kind: domain.SegmentCensored, Confidence: score, Reasons: reasons}
	}
	if score >= s.cfg.WarnSimilarityThreshold {
		notice := "possible offensive language"
		return classification{Kind: domain.SegmentWarning, Confidence: score, Reasons: reasons, Notice: &notice}
	}
	return classification{Kind: domain.SegmentClean}
}

func tokenizeWords(text string) []wordToken {
	var tokens []wordToken
	start := -1
	for i, r := range text {
		if unicode.IsLetter(r) || unicode.IsDigit(r) {
			if start == -1 {
				start = i
			}
			continue
		}
		if start != -1 {
			tokens = append(tokens, wordToken{
				Text:            text[start:i],
				Norm:            normalizeWord(text[start:i]),
				Start:           start,
				End:             i,
				HasMaskBoundary: hasCensorMaskAdjacent(text, start, i),
			})
			start = -1
		}
	}
	if start != -1 {
		tokens = append(tokens, wordToken{
			Text:            text[start:],
			Norm:            normalizeWord(text[start:]),
			Start:           start,
			End:             len(text),
			HasMaskBoundary: hasCensorMaskAdjacent(text, start, len(text)),
		})
	}
	return tokens
}

func hasCensorMaskAdjacent(text string, start int, end int) bool {
	if start > 0 {
		if r, _ := utf8.DecodeLastRuneInString(text[:start]); isCensorMaskRune(r) {
			return true
		}
	}
	if end < len(text) {
		if r, _ := utf8.DecodeRuneInString(text[end:]); isCensorMaskRune(r) {
			return true
		}
	}
	return false
}

func isCensorMaskRune(r rune) bool {
	switch r {
	case '*', '#':
		return true
	default:
		return false
	}
}

func buildSegments(text string, words []wordToken, classes []classification) ([]domain.ModerationSegment, string) {
	var segments []domain.ModerationSegment
	pos := 0
	rng := mathrand.New(mathrand.NewSource(time.Now().UnixNano()))
	for i, word := range words {
		if word.Start > pos {
			segments = append(segments, domain.ModerationSegment{Kind: domain.SegmentClean, Text: text[pos:word.Start], Start: pos, End: word.Start})
		}
		class := classes[i]
		seg := domain.ModerationSegment{Kind: class.Kind, Start: word.Start, End: word.End, Confidence: class.Confidence, Reasons: class.Reasons, Notice: class.Notice}
		switch class.Kind {
		case domain.SegmentCensored:
			seg.Text = maskWord(word.Text, rng, hardMask)
		case domain.SegmentWarning:
			seg.Text = maskWord(word.Text, rng, warnMask)
			hidden := word.Text
			seg.HiddenText = &hidden
		default:
			seg.Text = word.Text
		}
		segments = append(segments, seg)
		pos = word.End
	}
	if pos < len(text) {
		segments = append(segments, domain.ModerationSegment{Kind: domain.SegmentClean, Text: text[pos:], Start: pos, End: len(text)})
	}

	output := strings.Builder{}
	for _, seg := range segments {
		output.WriteString(seg.Text)
	}
	return segments, output.String()
}

func stateWasBlurred(state domain.ModerationState) bool {
	if strings.EqualFold(strings.TrimSpace(state.PayloadType), domain.ModerationPayloadImage) {
		return state.NeedsBlur
	}
	if strings.TrimSpace(state.RawText) == "" {
		return false
	}
	if !state.Clean || len(state.Warnings) > 0 {
		return true
	}
	return state.RawText != state.ModeratedText
}

var hardMask = []rune{'#', '$', '%', '&', '*', '@'}
var warnMask = []rune{'~', '!', '?', '^', '+'}

func maskWord(word string, rng *mathrand.Rand, symbols []rune) string {
	if word == "" || len(symbols) == 0 {
		return word
	}
	runes := []rune(word)
	for i := range runes {
		r := runes[i]
		if unicode.IsLetter(r) || unicode.IsDigit(r) {
			runes[i] = symbols[rng.Intn(len(symbols))]
		}
	}
	return string(runes)
}

func contextBoost(words []wordToken, idx int) float64 {
	boost := 0.0
	windowStart := idx - 2
	if windowStart < 0 {
		windowStart = 0
	}
	windowEnd := idx + 3
	if windowEnd > len(words) {
		windowEnd = len(words)
	}
	for i := windowStart; i < windowEnd; i++ {
		if i == idx {
			continue
		}
		if isPronoun(words[i].Norm) {
			boost += 0.15
		}
		if isNegativity(words[i].Norm) {
			boost += 0.1
		}
		if isIntensifier(words[i].Norm) {
			boost += 0.05
		}
	}
	if boost > 0.25 {
		boost = 0.25
	}
	return boost
}

func contextHasPronoun(words []wordToken, idx int) bool {
	windowStart := idx - 2
	if windowStart < 0 {
		windowStart = 0
	}
	windowEnd := idx + 3
	if windowEnd > len(words) {
		windowEnd = len(words)
	}
	for i := windowStart; i < windowEnd; i++ {
		if i == idx {
			continue
		}
		if isPronoun(words[i].Norm) {
			return true
		}
	}
	return false
}

func isPronoun(word string) bool {
	_, ok := pronouns[word]
	return ok
}

func isNegativity(word string) bool {
	_, ok := negativeHints[word]
	return ok
}

func isIntensifier(word string) bool {
	_, ok := intensifiers[word]
	return ok
}

func isInsult(word string) bool {
	_, ok := insultTerms[word]
	return ok
}

func (s *ModerationService) applyObfuscatedHardMatches(words []wordToken, classes []classification) {
	if len(words) < 2 {
		return
	}

	compactRunes, owners := compactWordRunes(words)
	if len(compactRunes) == 0 || len(owners) != len(compactRunes) {
		return
	}

	patterns := s.hardPatternsForCompactScan()
	for _, pattern := range patterns {
		patternRunes := []rune(pattern)
		if len(patternRunes) < 3 {
			continue
		}
		limit := len(compactRunes) - len(patternRunes)
		for start := 0; start <= limit; start++ {
			if !equalRunes(compactRunes[start:start+len(patternRunes)], patternRunes) {
				continue
			}
			startToken := owners[start]
			endToken := owners[start+len(patternRunes)-1]
			if startToken < 0 || endToken >= len(words) || startToken >= endToken {
				continue
			}
			if endToken-startToken > 4 {
				continue
			}
			if !looksLikeSplitObfuscation(words, startToken, endToken) {
				continue
			}
			for idx := startToken; idx <= endToken; idx++ {
				classes[idx] = forceCensored(classes[idx], "hard_obfuscated_split")
			}
		}
	}
}

func (s *ModerationService) hardPatternsForCompactScan() []string {
	seen := make(map[string]struct{})
	patterns := make([]string, 0, len(hardStems)+16)

	for _, norm := range s.lexicon.hardNorms() {
		if len([]rune(norm)) < 3 {
			continue
		}
		if _, exists := seen[norm]; exists {
			continue
		}
		seen[norm] = struct{}{}
		patterns = append(patterns, norm)
	}
	for _, stem := range hardStems {
		if len([]rune(stem)) < 3 {
			continue
		}
		if _, exists := seen[stem]; exists {
			continue
		}
		seen[stem] = struct{}{}
		patterns = append(patterns, stem)
	}
	return patterns
}

func compactWordRunes(words []wordToken) ([]rune, []int) {
	compact := make([]rune, 0, len(words)*3)
	owners := make([]int, 0, len(words)*3)
	for idx, word := range words {
		if word.Norm == "" {
			continue
		}
		for _, r := range word.Norm {
			compact = append(compact, r)
			owners = append(owners, idx)
		}
	}
	return compact, owners
}

func equalRunes(a []rune, b []rune) bool {
	if len(a) != len(b) {
		return false
	}
	for i := range a {
		if a[i] != b[i] {
			return false
		}
	}
	return true
}

func looksLikeSplitObfuscation(words []wordToken, startToken int, endToken int) bool {
	tokenCount := endToken - startToken + 1
	if tokenCount >= 3 {
		return true
	}
	for i := startToken; i <= endToken; i++ {
		if utf8.RuneCountInString(words[i].Norm) <= 2 {
			return true
		}
	}
	return false
}

func forceCensored(current classification, reason string) classification {
	out := current
	out.Kind = domain.SegmentCensored
	out.Confidence = math.Max(out.Confidence, 0.95)
	out.Reasons = appendIfMissing(out.Reasons, reason)
	out.Notice = nil
	return out
}

func matchesStem(word string, stems []string) bool {
	for _, stem := range stems {
		if containsStem(word, stem) {
			return true
		}
	}
	return false
}

func clamp(value float64, min float64, max float64) float64 {
	if value < min {
		return min
	}
	if value > max {
		return max
	}
	return value
}

func appendIfMissing(items []string, item string) []string {
	for _, existing := range items {
		if existing == item {
			return items
		}
	}
	return append(items, item)
}

func uniqueStrings(items []string) []string {
	if len(items) == 0 {
		return nil
	}
	seen := make(map[string]struct{}, len(items))
	out := make([]string, 0, len(items))
	for _, item := range items {
		if _, exists := seen[item]; exists {
			continue
		}
		seen[item] = struct{}{}
		out = append(out, item)
	}
	return out
}

const (
	imageHashKindDHash = "dhash"
	imageHashKindExact = "sha256"
)

type parsedImageHash struct {
	Kind  string
	Value string
	DHash uint64
}

func parseImageHash(hash string) (parsedImageHash, bool) {
	normalized := normalizeImageHash(hash)
	if normalized == "" {
		return parsedImageHash{}, false
	}
	parts := strings.SplitN(normalized, ":", 2)
	if len(parts) == 1 {
		parsed, ok := parseDHash(parts[0])
		if !ok {
			return parsedImageHash{}, false
		}
		return parsedImageHash{
			Kind:  imageHashKindDHash,
			Value: encodeDHash(parsed),
			DHash: parsed,
		}, true
	}
	switch parts[0] {
	case imageHashKindDHash:
		parsed, ok := parseDHash(parts[1])
		if !ok {
			return parsedImageHash{}, false
		}
		return parsedImageHash{
			Kind:  imageHashKindDHash,
			Value: encodeDHash(parsed),
			DHash: parsed,
		}, true
	case imageHashKindExact:
		if len(parts[1]) != 64 {
			return parsedImageHash{}, false
		}
		if _, err := hex.DecodeString(parts[1]); err != nil {
			return parsedImageHash{}, false
		}
		return parsedImageHash{
			Kind:  imageHashKindExact,
			Value: imageHashKindExact + ":" + parts[1],
		}, true
	default:
		return parsedImageHash{}, false
	}
}

func normalizeImageHash(hash string) string {
	return strings.ToLower(strings.TrimSpace(hash))
}

func canonicalizeImageHash(hash string) (string, bool) {
	parsed, ok := parseImageHash(hash)
	if !ok {
		return "", false
	}
	return parsed.Value, true
}

func parseDHash(hash string) (uint64, bool) {
	hash = strings.TrimSpace(hash)
	if hash == "" {
		return 0, false
	}
	decoded, err := hex.DecodeString(hash)
	if err != nil {
		return 0, false
	}
	if len(decoded) != 8 {
		return 0, false
	}
	var value uint64
	for _, b := range decoded {
		value = (value << 8) | uint64(b)
	}
	return value, true
}

func encodeDHash(hash uint64) string {
	buf := make([]byte, 8)
	for i := 7; i >= 0; i-- {
		buf[i] = byte(hash & 0xff)
		hash >>= 8
	}
	return imageHashKindDHash + ":" + hex.EncodeToString(buf)
}

func hashSimilarity(distance int) float64 {
	if distance < 0 {
		return 0
	}
	if distance > 64 {
		return 0
	}
	return 1.0 - float64(distance)/64.0
}

func validateUserID(userID uuid.UUID) error {
	if userID == uuid.Nil {
		return domain.ErrInvalidUserID
	}
	return nil
}

func parseOptionalUserID(raw *string) (*uuid.UUID, error) {
	if raw == nil {
		return nil, nil
	}
	trimmed := strings.TrimSpace(*raw)
	if trimmed == "" {
		return nil, nil
	}
	parsed, err := uuid.Parse(trimmed)
	if err != nil {
		return nil, domain.ErrInvalidUserID
	}
	return &parsed, nil
}

func requireUserID(userID *uuid.UUID) (uuid.UUID, error) {
	if userID == nil {
		return uuid.Nil, domain.ErrInvalidUserID
	}
	if err := validateUserID(*userID); err != nil {
		return uuid.Nil, err
	}
	return *userID, nil
}

func ensureThresholds(cfg ModerationConfig) error {
	if cfg.WarnSimilarityThreshold >= cfg.HardSimilarityThreshold {
		return errors.New("WARN_SIMILARITY_THRESHOLD must be less than HARD_SIMILARITY_THRESHOLD")
	}
	if cfg.HardDeviationThreshold <= 0 || cfg.HardDeviationThreshold > 1 {
		return errors.New("HARD_DEVIATION_THRESHOLD must be within (0,1]")
	}
	if cfg.HardMaskedDeviationThreshold <= 0 || cfg.HardMaskedDeviationThreshold > 1 {
		return errors.New("HARD_MASKED_DEVIATION_THRESHOLD must be within (0,1]")
	}
	if cfg.HardMaskedDeviationThreshold > cfg.HardDeviationThreshold {
		return errors.New("HARD_MASKED_DEVIATION_THRESHOLD must be less than or equal to HARD_DEVIATION_THRESHOLD")
	}
	return nil
}

func (s *ModerationService) ValidateConfig() error {
	return ensureThresholds(s.cfg)
}
