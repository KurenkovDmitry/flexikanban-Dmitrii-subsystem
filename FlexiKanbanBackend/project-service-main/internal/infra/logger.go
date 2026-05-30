package infra

import (
	"log"
	"os"
)

// NewLogger returns a basic stdlib logger; swap with Zap later if needed.
func NewLogger(level string) *log.Logger {
	flags := log.LstdFlags | log.LUTC
	return log.New(os.Stdout, "["+level+"] ", flags)
}
