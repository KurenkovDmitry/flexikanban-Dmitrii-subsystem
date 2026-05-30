package storage

import (
	"compress/gzip"
	"context"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"strings"

	"github.com/google/uuid"
)

type LocalFileStorage struct {
	root string
	abs  string
}

func NewLocalFileStorage(root string) (*LocalFileStorage, error) {
	if root == "" {
		return nil, fmt.Errorf("storage root is empty")
	}
	abs, err := filepath.Abs(root)
	if err != nil {
		return nil, fmt.Errorf("resolve storage root: %w", err)
	}
	return &LocalFileStorage{root: root, abs: abs}, nil
}

func (s *LocalFileStorage) SaveCompressed(_ context.Context, projectID uuid.UUID, fileID uuid.UUID, src io.Reader) (string, error) {
	projectDir := filepath.Join(s.abs, projectID.String(), "files")
	if err := os.MkdirAll(projectDir, 0o750); err != nil {
		return "", err
	}

	tmp, err := os.CreateTemp(projectDir, fileID.String()+"-*.tmp")
	if err != nil {
		return "", err
	}

	gz, err := gzip.NewWriterLevel(tmp, gzip.DefaultCompression)
	if err != nil {
		_ = tmp.Close()
		_ = os.Remove(tmp.Name())
		return "", err
	}

	if _, err := io.Copy(gz, src); err != nil {
		_ = gz.Close()
		_ = tmp.Close()
		_ = os.Remove(tmp.Name())
		return "", err
	}
	if err := gz.Close(); err != nil {
		_ = tmp.Close()
		_ = os.Remove(tmp.Name())
		return "", err
	}
	if err := tmp.Close(); err != nil {
		_ = os.Remove(tmp.Name())
		return "", err
	}

	finalPath := filepath.Join(projectDir, fileID.String()+".gz")
	if err := os.Rename(tmp.Name(), finalPath); err != nil {
		_ = os.Remove(tmp.Name())
		return "", err
	}
	_ = os.Chmod(finalPath, 0o640)

	rel, err := filepath.Rel(s.abs, finalPath)
	if err != nil {
		return "", err
	}
	return filepath.ToSlash(rel), nil
}

func (s *LocalFileStorage) OpenCompressed(_ context.Context, relativePath string) (io.ReadCloser, error) {
	fullPath, err := s.securePath(relativePath)
	if err != nil {
		return nil, err
	}
	return os.Open(fullPath)
}

func (s *LocalFileStorage) Delete(_ context.Context, relativePath string) error {
	fullPath, err := s.securePath(relativePath)
	if err != nil {
		return err
	}
	if err := os.Remove(fullPath); err != nil && !os.IsNotExist(err) {
		return err
	}
	return nil
}

func (s *LocalFileStorage) securePath(relativePath string) (string, error) {
	clean := filepath.Clean(relativePath)
	if clean == "." || strings.HasPrefix(clean, "..") || strings.Contains(clean, ".."+string(os.PathSeparator)) {
		return "", fmt.Errorf("invalid path")
	}
	full := filepath.Join(s.abs, clean)
	fullAbs, err := filepath.Abs(full)
	if err != nil {
		return "", err
	}
	if !strings.HasPrefix(fullAbs, s.abs+string(os.PathSeparator)) && fullAbs != s.abs {
		return "", fmt.Errorf("invalid path")
	}
	return fullAbs, nil
}
