package app

import (
 "errors"
 "os"
 "path/filepath"
 "testing"
 "project-service-main/internal/domain"
)

func TestExternalFileSignatures(t *testing.T) {
 t.Parallel()

 if !isJPEG([]byte{0xFF, 0xD8, 0xFF, 0x00}) {
 t.Fatalf("expected.jpeg-signature=true actual=false")
 }
 if !isPNG([]byte{0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A}) {
 t.Fatalf("expected.png-signature=true actual=false")
 }
 if !isPDF([]byte("%PDF-1.7")) {
 t.Fatalf("expected.pdf-signature=true actual=false")
 }
 if !isZip([]byte{0x50, 0x4B, 0x03, 0x04}) {
 t.Fatalf("expected.zip-signature=true actual=false")
 }
}

func TestExternalValidateSVGAndPDFContent(t *testing.T) {
 t.Parallel()

 tempDir := t.TempDir()

 safeSVGPath := filepath.Join(tempDir, "safe.svg")
 safeSVG := []byte("<svg xmlns=\"http://www.w3.org/2000/svg\"><rect width=\"1\" height=\"1\"/></svg>")
 if err := os.WriteFile(safeSVGPath, safeSVG, 0644); err != nil {
 t.Fatalf("write.safe-svg expected.error=nil actual.error=%v", err)
 }
 if err := validateSVG(safeSVGPath); err != nil {
 t.Fatalf("validate.safe-svg expected.error=nil actual.error=%v", err)
 }

 badSVGPath := filepath.Join(tempDir, "bad.svg")
 badSVG := []byte("<svg><script>alert(1)</script></svg>")
 if err := os.WriteFile(badSVGPath, badSVG, 0644); err != nil {
 t.Fatalf("write.bad-svg expected.error=nil actual.error=%v", err)
 }
 if err := validateSVG(badSVGPath); err == nil {
 t.Fatalf("validate.bad-svg expected.error actual.error=nil")
 }

 badPDFPath := filepath.Join(tempDir, "bad.pdf")
 badPDF := []byte("%PDF-1.7 /JavaScript")
 if err := os.WriteFile(badPDFPath, badPDF, 0644); err != nil {
 t.Fatalf("write.bad-pdf expected.error=nil actual.error=%v", err)
 }
 if err := validatePDF(badPDFPath); err == nil {
 t.Fatalf("validate.bad-pdf expected.error actual.error=nil")
 }
}

func TestExternalValidateFileUploadBasicCases(t *testing.T) {
 t.Parallel()

 tempDir := t.TempDir()
 pngPath := filepath.Join(tempDir, "avatar.png")
 pngBytes := []byte{0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00}
 if err := os.WriteFile(pngPath, pngBytes, 0644); err != nil {
 t.Fatalf("write.png expected.error=nil actual.error=%v", err)
 }

 fileType, err := validateFileUpload(pngPath, "avatar.png", int64(len(pngBytes)), pngBytes)
 if err != nil {
 t.Fatalf("validate.png expected.error=nil actual.error=%v", err)
 }
 if fileType != "image/png" {
 t.Fatalf("expected.fileType=image/png actual.fileType=%s", fileType)
 }

 if _, err := validateFileUpload(pngPath, "avatar.exe", int64(len(pngBytes)), pngBytes); !errors.Is(err, domain.ErrUnsupported) {
 t.Fatalf("input.bad-ext expected=ErrUnsupported actual.error=%v", err)
 }
}

func TestExternalSafeZipName(t *testing.T) {
 t.Parallel()

 if !isSafeZipName("folder/file.txt") {
 t.Fatalf("expected.safe-name=true actual=false")
 }
 if isSafeZipName("../file.txt") {
 t.Fatalf("expected.traversal=false actual=true")
 }
 if isSafeZipName("C:/file.txt") {
 t.Fatalf("expected.drive-path=false actual=true")
 }
}
