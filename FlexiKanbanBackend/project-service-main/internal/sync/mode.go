package sync

import (
	"os"
	"strings"
)

// Mode defines how user synchronization should run.
type Mode string

const (
	ModeKafka    Mode = "kafka"
	ModeGRPC     Mode = "grpc"
	ModeMock     Mode = "mock"
	ModeDisabled Mode = "disabled"
)

// LoadMode reads USER_SYNC_MODE and returns the mode, the raw value, and whether it was recognized.
func LoadMode() (Mode, string, bool) {
	raw := strings.TrimSpace(os.Getenv("USER_SYNC_MODE"))
	if raw == "" {
		return ModeKafka, "", true
	}
	switch strings.ToLower(raw) {
	case "kafka", "on", "true", "1":
		return ModeKafka, raw, true
	case "grpc":
		return ModeGRPC, raw, true
	case "mock":
		return ModeMock, raw, true
	case "off", "disabled", "disable", "none", "false", "0":
		return ModeDisabled, raw, true
	default:
		return ModeKafka, raw, false
	}
}
