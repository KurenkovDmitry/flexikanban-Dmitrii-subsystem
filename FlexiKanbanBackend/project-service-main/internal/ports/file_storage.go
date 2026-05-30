package ports

import (
	"context"
	"io"

	"github.com/google/uuid"
)

type FileStorage interface {
	SaveCompressed(ctx context.Context, projectID uuid.UUID, fileID uuid.UUID, src io.Reader) (string, error)
	OpenCompressed(ctx context.Context, relativePath string) (io.ReadCloser, error)
	Delete(ctx context.Context, relativePath string) error
}
