package app

import (
	"archive/zip"
	"bytes"
	"net/http"
	"os"
	"path/filepath"
	"regexp"
	"strings"

	"project-service-main/internal/domain"
)

const maxFileNameLen = 200

var svgDangerousPattern = regexp.MustCompile(`(?i)<\s*script|<\s*foreignobject|on[a-z]+\s*=|javascript:|<!\s*doctype|<!\s*entity`)

func validateFileUpload(path, filename string, size int64, sniff []byte) (string, error) {
	baseName := filepath.Base(filename)
	if baseName == "." || baseName == string(os.PathSeparator) || baseName == "" {
		return "", domain.ErrInvalidInput
	}
	if len(baseName) > maxFileNameLen {
		return "", domain.ErrInvalidInput
	}
	if size <= 0 || size > MaxFileSizeBytes {
		return "", domain.ErrTooLarge
	}
	if len(sniff) == 0 {
		return "", domain.ErrInvalidInput
	}

	ext := strings.ToLower(filepath.Ext(baseName))
	contentType := normalizeContentType(http.DetectContentType(sniff))

	switch ext {
	case ".jpg", ".jpeg":
		if !isJPEG(sniff) {
			return "", domain.ErrUnsupported
		}
		return "image/jpeg", nil
	case ".png":
		if !isPNG(sniff) {
			return "", domain.ErrUnsupported
		}
		return "image/png", nil
	case ".heic", ".heif":
		if !isHEIC(sniff) {
			return "", domain.ErrUnsupported
		}
		return "image/heic", nil
	case ".pdf":
		if !isPDF(sniff) {
			return "", domain.ErrUnsupported
		}
		if err := validatePDF(path); err != nil {
			return "", err
		}
		return "application/pdf", nil
	case ".svg":
		if contentType != "image/svg+xml" && !isTextContent(contentType) {
			return "", domain.ErrUnsupported
		}
		if err := validateSVG(path); err != nil {
			return "", err
		}
		return "image/svg+xml", nil
	case ".zip":
		if !isZip(sniff) {
			return "", domain.ErrUnsupported
		}
		if err := validateZipBomb(path, size); err != nil {
			return "", err
		}
		return "application/zip", nil
	default:
		return "", domain.ErrUnsupported
	}
}

func normalizeContentType(contentType string) string {
	if contentType == "" {
		return ""
	}
	parts := strings.Split(contentType, ";")
	return strings.TrimSpace(parts[0])
}

func isTextContent(contentType string) bool {
	return strings.HasPrefix(contentType, "text/") || contentType == "application/json" || contentType == "application/xml" || contentType == "image/svg+xml"
}

func isJPEG(sniff []byte) bool {
	return len(sniff) >= 3 && sniff[0] == 0xFF && sniff[1] == 0xD8 && sniff[2] == 0xFF
}

func isPNG(sniff []byte) bool {
	return len(sniff) >= 8 && bytes.Equal(sniff[:8], []byte{0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A})
}

func isPDF(sniff []byte) bool {
	return len(sniff) >= 5 && bytes.Equal(sniff[:5], []byte("%PDF-"))
}

func isZip(sniff []byte) bool {
	if len(sniff) < 4 {
		return false
	}
	return bytes.Equal(sniff[:4], []byte{'P', 'K', 0x03, 0x04}) ||
		bytes.Equal(sniff[:4], []byte{'P', 'K', 0x05, 0x06}) ||
		bytes.Equal(sniff[:4], []byte{'P', 'K', 0x07, 0x08})
}

func isHEIC(sniff []byte) bool {
	if len(sniff) < 12 {
		return false
	}
	if string(sniff[4:8]) != "ftyp" {
		return false
	}
	brand := string(sniff[8:12])
	switch brand {
	case "heic", "heix", "hevc", "hevx", "mif1", "msf1":
		return true
	default:
		return false
	}
}

func validateSVG(path string) error {
	payload, err := os.ReadFile(path)
	if err != nil {
		return err
	}
	if bytes.Contains(payload, []byte{0}) {
		return domain.ErrUnsupported
	}
	lowered := strings.ToLower(string(payload))
	if !strings.Contains(lowered, "<svg") {
		return domain.ErrUnsupported
	}
	if svgDangerousPattern.MatchString(lowered) {
		return domain.ErrInvalidInput
	}
	return nil
}

func validatePDF(path string) error {
	payload, err := os.ReadFile(path)
	if err != nil {
		return err
	}
	lowered := bytes.ToLower(payload)
	if bytes.Contains(lowered, []byte("/javascript")) ||
		bytes.Contains(lowered, []byte("/js")) ||
		bytes.Contains(lowered, []byte("/launch")) ||
		bytes.Contains(lowered, []byte("/embeddedfile")) ||
		bytes.Contains(lowered, []byte("/richmedia")) ||
		bytes.Contains(lowered, []byte("/openaction")) ||
		bytes.Contains(lowered, []byte("/aa")) {
		return domain.ErrInvalidInput
	}
	return nil
}

func validateZipBomb(path string, size int64) error {
	file, err := os.Open(path)
	if err != nil {
		return err
	}
	defer file.Close()

	reader, err := zip.NewReader(file, size)
	if err != nil {
		return domain.ErrInvalidInput
	}
	if len(reader.File) > MaxZipEntries {
		return domain.ErrInvalidInput
	}

	var totalUncompressed uint64
	for _, entry := range reader.File {
		if entry.Flags&0x1 != 0 {
			return domain.ErrInvalidInput
		}
		if !isSafeZipName(entry.Name) {
			return domain.ErrInvalidInput
		}
		if entry.UncompressedSize64 == 0 {
			continue
		}
		totalUncompressed += entry.UncompressedSize64
		if totalUncompressed > MaxZipTotalUncompressedBytes {
			return domain.ErrTooLarge
		}
		if entry.CompressedSize64 == 0 {
			return domain.ErrInvalidInput
		}
		if entry.UncompressedSize64 > entry.CompressedSize64*MaxZipCompressionRatio {
			return domain.ErrInvalidInput
		}
	}
	return nil
}

func isSafeZipName(name string) bool {
	if name == "" {
		return false
	}
	clean := filepath.Clean(name)
	if clean == "." || strings.HasPrefix(clean, "..") || strings.Contains(clean, "../") || strings.Contains(clean, `..\`) {
		return false
	}
	if strings.HasPrefix(clean, "/") || strings.HasPrefix(clean, `\`) {
		return false
	}
	if strings.Contains(clean, ":") {
		return false
	}
	if len(clean) > 255 {
		return false
	}
	return true
}
