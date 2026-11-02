package dlutil

import (
	"errors"
	"fmt"

	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
)

// Failure classifies a downloader error for the caller. Errors that already
// say the content itself is the problem (unavailable, no media) are returned
// as-is; anything else is wrapped with domain.ErrDownloadFailed. The original
// chain is kept so the full reason reaches logs and error reports.
func Failure(err error) error {
	if errors.Is(err, domain.ErrContentUnavailable) || errors.Is(err, domain.ErrNoMedia) {
		return err
	}
	return fmt.Errorf("%w: %w", domain.ErrDownloadFailed, err)
}
