package app

import (
	"testing"

	"moderation-service/internal/domain"
)

func TestFileModeration_ImageSimilarityCases(t *testing.T) {
	t.Parallel()

	const knownHash = 0x0123456789abcdef
	service := &ModerationService{
		cfg: ModerationConfig{
			ImageBlockDistance: 8,
			ImageWarnDistance:  14,
		},
		images: newImageCache(),
	}
	service.images.replace([]uint64{knownHash}, nil)

	cases := []struct {
		name           string
		hash           uint64
		expectedStatus domain.ImageStatus
	}{
		{
			name:           "exact_match_blocked",
			hash:           knownHash,
			expectedStatus: domain.ImageStatusBlocked,
		},
		{
			name:           "close_match_blocked",
			hash:           knownHash ^ ((1 << 7) | (1 << 15) | (1 << 31) | (1 << 47) | (1 << 55) | (1 << 62) | (1 << 9)),
			expectedStatus: domain.ImageStatusBlocked,
		},
		{
			name:           "medium_match_warning",
			hash:           knownHash ^ ((1 << 1) | (1 << 5) | (1 << 9) | (1 << 13) | (1 << 17) | (1 << 21) | (1 << 25) | (1 << 29) | (1 << 33) | (1 << 37) | (1 << 41) | (1 << 45)),
			expectedStatus: domain.ImageStatusWarning,
		},
		{
			name:           "far_match_clean",
			hash:           0xfedcba9876543210,
			expectedStatus: domain.ImageStatusClean,
		},
	}

	for _, tc := range cases {
		tc := tc
		t.Run(tc.name, func(t *testing.T) {
			t.Parallel()

			result := service.ModerateImage(tc.hash)
			if result.Status != tc.expectedStatus {
				t.Fatalf(
					"input.hash=%016x expected.status=%q actual.status=%q expected.block_distance=%d expected.warn_distance=%d actual.similarity=%.4f",
					tc.hash,
					tc.expectedStatus,
					result.Status,
					service.cfg.ImageBlockDistance,
					service.cfg.ImageWarnDistance,
					result.Similarity,
				)
			}
		})
	}
}
