package app

import (
	"context"
	"testing"

	"moderation-service/internal/domain"
)

func TestTextModeration_FuzzyCases(t *testing.T) {
	t.Parallel()

	svc := newFuzzyTestService()
	cases := []struct {
		name             string
		input            string
		expectedClean    bool
		expectedModified bool
	}{
		{
			name:             "masked_deviation",
			input:            "ху*",
			expectedClean:    false,
			expectedModified: true,
		},
		{
			name:             "benign_word",
			input:            "художник",
			expectedClean:    true,
			expectedModified: false,
		},
		{
			name:             "stem_extension",
			input:            "хуйня",
			expectedClean:    false,
			expectedModified: true,
		},
		{
			name:             "split_obfuscation",
			input:            "х у й",
			expectedClean:    false,
			expectedModified: true,
		},
		{
			name:             "mixed_script_obfuscation",
			input:            "xуйня",
			expectedClean:    false,
			expectedModified: true,
		},
	}

	for _, tc := range cases {
		tc := tc
		t.Run(tc.name, func(t *testing.T) {
			t.Parallel()

			result, err := svc.ModerateText(context.Background(), tc.input)
			if err != nil {
				t.Fatalf("input=%q expected.error=nil actual.error=%v", tc.input, err)
			}
			modified := result.Text != tc.input

			if result.Clean != tc.expectedClean {
				t.Fatalf(
					"input=%q expected.clean=%v actual.clean=%v expected.text_changed=%v actual.text_changed=%v expected.text=%q actual.text=%q",
					tc.input,
					tc.expectedClean,
					result.Clean,
					tc.expectedModified,
					modified,
					tc.input,
					result.Text,
				)
			}
			if modified != tc.expectedModified {
				t.Fatalf(
					"input=%q expected.text_changed=%v actual.text_changed=%v expected.clean=%v actual.clean=%v expected.text=%q actual.text=%q",
					tc.input,
					tc.expectedModified,
					modified,
					tc.expectedClean,
					result.Clean,
					tc.input,
					result.Text,
				)
			}
		})
	}
}

func newFuzzyTestService() *ModerationService {
	service := &ModerationService{
		cfg: ModerationConfig{
			HardSimilarityThreshold:      0.86,
			WarnSimilarityThreshold:      0.72,
			HardDeviationThreshold:       0.67,
			HardMaskedDeviationThreshold: 0.60,
		},
		lexicon: newLexiconCache(),
		images:  newImageCache(),
	}
	service.lexicon.replaceTerms([]domain.LexiconTerm{
		{
			Term:       "хуй",
			Normalized: normalizeWord("хуй"),
			Severity:   domain.SeverityHard,
			Source:     "test",
		},
	}, allowTerms)
	return service
}
