package domain

import "errors"

var (
	ErrInvalidInput         = errors.New("invalid input")
	ErrNotFound             = errors.New("not found")
	ErrUnauthorized         = errors.New("unauthorized")
	ErrForbidden            = errors.New("forbidden")
	ErrUnsupported          = errors.New("unsupported media type")
	ErrTooLarge             = errors.New("payload too large")
	ErrInternal             = errors.New("internal error")
	ErrInvalidJSON          = errors.New("invalid json")
	ErrInvalidUserID        = errors.New("invalid user_id")
	ErrInvalidFile          = errors.New("invalid file")
	ErrFileRequired         = errors.New("file is required")
	ErrInvalidMultipartData = errors.New("invalid multipart data")
	ErrAdminKeyRequired     = errors.New("admin key required")
	ErrAdminKeyInvalid      = errors.New("admin key invalid")
	ErrInvalidTerm          = errors.New("invalid term")
	ErrInvalidHash          = errors.New("invalid hash")
	ErrUnsupportedFile      = errors.New("unsupported file")
	ErrMissingText          = errors.New("text is required")
	ErrMissingReportTerm    = errors.New("term is required")
	ErrMissingReportHash    = errors.New("hash is required")
	ErrMongoURIRequired     = errors.New("MONGODB_URI required")
)
