package domain

type Severity string

type SegmentKind string

type ImageStatus string

const (
	SeverityHard Severity = "hard"
	SeveritySoft Severity = "soft"

	SegmentClean    SegmentKind = "clean"
	SegmentCensored SegmentKind = "censored"
	SegmentWarning  SegmentKind = "warning"

	ImageStatusClean   ImageStatus = "clean"
	ImageStatusWarning ImageStatus = "warning"
	ImageStatusBlocked ImageStatus = "blocked"
)

type ModerationSegment struct {
	Kind       SegmentKind `json:"kind"`
	Text       string      `json:"text"`
	HiddenText *string     `json:"hidden_text,omitempty"`
	Start      int         `json:"start"`
	End        int         `json:"end"`
	Confidence float64     `json:"confidence,omitempty"`
	Reasons    []string    `json:"reasons,omitempty"`
	Notice     *string     `json:"notice,omitempty"`
}

type ModerationResult struct {
	Clean    bool                `json:"clean"`
	Text     string              `json:"text"`
	Segments []ModerationSegment `json:"segments"`
	Warnings []string            `json:"warnings,omitempty"`
}

type ImageModerationResult struct {
	Status     ImageStatus `json:"status"`
	Hash       string      `json:"hash"`
	Similarity float64     `json:"similarity,omitempty"`
	Warning    string      `json:"warning,omitempty"`
}

type LexiconTerm struct {
	Term       string
	Normalized string
	Severity   Severity
	Source     string
}

type ImageHash struct {
	Hash   string
	Source string
}
