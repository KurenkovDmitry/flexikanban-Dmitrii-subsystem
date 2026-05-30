package app

import (
	"errors"

	"project-service-main/internal/domain"
)

func isInaccessibleProjectScopeError(err error) bool {
	return errors.Is(err, domain.ErrNotFound) || errors.Is(err, domain.ErrForbidden)
}
