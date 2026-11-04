package composite

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"strings"

	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
)

type Downloader struct {
	backends []domain.Downloader
	log      *slog.Logger
}

func New(log *slog.Logger, backends ...domain.Downloader) *Downloader {
	return &Downloader{
		backends: backends,
		log:      log,
	}
}

func (d *Downloader) DownloadMedia(ctx context.Context, url string, platform domain.Platform) (*domain.MediaResult, error) {
	var failures backendFailures
	for _, b := range d.backends {
		if !b.Supports(platform) {
			continue
		}
		backendName := fmt.Sprintf("%T", b)

		result, err := b.DownloadMedia(ctx, url)
		if err == nil {
			d.log.Debug("backend media succeeded", "backend", backendName)
			return result, nil
		}
		if !errors.Is(err, domain.ErrNotImplemented) {
			d.log.Warn("media download failed, trying next", "error", err, "backend", backendName)
			failures.add(backendName, err)
			continue
		}

		// Backend doesn't support multi-media — fallback to single Download + wrap.
		video, err := b.Download(ctx, url)
		if err == nil {
			d.log.Debug("backend single download succeeded (media fallback)", "backend", backendName)
			return &domain.MediaResult{
				Items: []domain.MediaItem{{
					Type:     domain.MediaVideo,
					FilePath: video.FilePath,
					Size:     video.Size,
				}},
				Title:    video.Title,
				Platform: platform,
				URL:      url,
			}, nil
		}
		d.log.Warn("downloader failed, trying next", "error", err, "backend", backendName)
		failures.add(backendName, err)
	}
	if err := failures.err(); err != nil {
		return nil, err
	}
	return nil, domain.ErrUnsupportedPlatform
}

func (d *Downloader) Download(ctx context.Context, url string, platform domain.Platform) (*domain.Video, error) {
	var failures backendFailures
	for _, b := range d.backends {
		if !b.Supports(platform) {
			continue
		}
		backendName := fmt.Sprintf("%T", b)
		d.log.Debug("trying backend", "backend", backendName, "platform", platform.String())
		video, err := b.Download(ctx, url)
		if err == nil {
			d.log.Debug("backend succeeded", "backend", backendName)
			return video, nil
		}
		d.log.Warn("downloader failed, trying next",
			"error", err,
			"backend", backendName,
		)
		failures.add(backendName, err)
	}
	if err := failures.err(); err != nil {
		return nil, err
	}
	return nil, domain.ErrUnsupportedPlatform
}

// backendFailures collects the error of every backend that was tried.
// The message lists all of them, so an early backend's reason is not lost
// behind the fallback's. The error class (errors.Is) comes from the first
// definitive answer about the content — unavailable or no media — because a
// later backend failing to parse the same post says nothing new; without such
// an answer it comes from the last backend.
type backendFailures struct {
	messages   []string
	last       error
	definitive error
}

func (f *backendFailures) add(backend string, err error) {
	f.last = fmt.Errorf("%s: %w", backend, err)
	f.messages = append(f.messages, f.last.Error())
	if f.definitive == nil && isDefinitive(err) {
		f.definitive = f.last
	}
}

func (f *backendFailures) err() error {
	if f.last == nil {
		return nil
	}
	cause := f.last
	if f.definitive != nil {
		cause = f.definitive
	}
	if len(f.messages) == 1 {
		return cause
	}
	return &joinedError{msg: strings.Join(f.messages, "; "), cause: cause}
}

func isDefinitive(err error) bool {
	return errors.Is(err, domain.ErrContentUnavailable) || errors.Is(err, domain.ErrNoMedia)
}

type joinedError struct {
	msg   string
	cause error
}

func (e *joinedError) Error() string { return e.msg }
func (e *joinedError) Unwrap() error { return e.cause }
