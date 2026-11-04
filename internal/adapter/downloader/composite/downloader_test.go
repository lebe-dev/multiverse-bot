package composite_test

import (
	"context"
	"errors"
	"fmt"
	"io"
	"log/slog"
	"strings"
	"testing"

	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/downloader/composite"
	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
)

type failingBackend struct {
	err error
}

func (b *failingBackend) Supports(domain.Platform) bool { return true }

func (b *failingBackend) Download(context.Context, string) (*domain.Video, error) {
	return nil, b.err
}

func (b *failingBackend) DownloadMedia(context.Context, string) (*domain.MediaResult, error) {
	return nil, domain.ErrNotImplemented
}

type okBackend struct{}

func (okBackend) Supports(domain.Platform) bool { return true }

func (okBackend) Download(context.Context, string) (*domain.Video, error) {
	return &domain.Video{FilePath: "/tmp/video.mp4"}, nil
}

func (okBackend) DownloadMedia(context.Context, string) (*domain.MediaResult, error) {
	return nil, domain.ErrNotImplemented
}

func quietLog() *slog.Logger { return slog.New(slog.NewTextHandler(io.Discard, nil)) }

func TestDownloadErrorMentionsEveryFailedBackend(t *testing.T) {
	first := &failingBackend{err: fmt.Errorf("%w: android api returned 404", domain.ErrDownloadFailed)}
	last := &failingBackend{err: fmt.Errorf("%w: marker not found", domain.ErrNoMedia)}
	d := composite.New(quietLog(), first, last)

	for name, call := range map[string]func() error{
		"Download": func() error {
			_, err := d.Download(t.Context(), "https://example.com", domain.PlatformThreads)
			return err
		},
		"DownloadMedia": func() error {
			_, err := d.DownloadMedia(t.Context(), "https://example.com", domain.PlatformThreads)
			return err
		},
	} {
		err := call()
		if err == nil {
			t.Fatalf("%s: expected an error", name)
		}
		msg := err.Error()
		if !strings.Contains(msg, "android api returned 404") || !strings.Contains(msg, "marker not found") {
			t.Errorf("%s: error %q must mention both backends", name, msg)
		}
		// The definitive answer (no media) wins over the generic failure.
		if !errors.Is(err, domain.ErrNoMedia) {
			t.Errorf("%s: error %v must keep the definitive class", name, err)
		}
		if errors.Is(err, domain.ErrDownloadFailed) {
			t.Errorf("%s: error %v must not be reported as a download failure", name, err)
		}
	}
}

func TestDownloadDefinitiveAnswerWinsOverLaterFailure(t *testing.T) {
	for name, class := range map[string]error{
		"no media":    domain.ErrNoMedia,
		"unavailable": domain.ErrContentUnavailable,
	} {
		t.Run(name, func(t *testing.T) {
			first := &failingBackend{err: fmt.Errorf("%w: media_type 19 has no video", class)}
			last := &failingBackend{err: fmt.Errorf("%w: empty edges array", domain.ErrDownloadFailed)}
			d := composite.New(quietLog(), first, last)

			_, err := d.Download(t.Context(), "https://example.com", domain.PlatformThreads)
			if !errors.Is(err, class) {
				t.Errorf("Download() error = %v, want %v from the backend that saw the post", err, class)
			}
			if errors.Is(err, domain.ErrDownloadFailed) {
				t.Errorf("Download() error = %v must not be reported as a download failure", err)
			}
			if err == nil || !strings.Contains(err.Error(), "empty edges array") {
				t.Errorf("Download() error = %v must still mention every backend", err)
			}

			_, err = d.DownloadMedia(t.Context(), "https://example.com", domain.PlatformThreads)
			if !errors.Is(err, class) {
				t.Errorf("DownloadMedia() error = %v, want %v", err, class)
			}
		})
	}
}

func TestDownloadSingleFailureKeepsPlainMessage(t *testing.T) {
	d := composite.New(quietLog(), &failingBackend{err: errors.New("boom")})

	_, err := d.Download(t.Context(), "https://example.com", domain.PlatformThreads)
	if err == nil || err.Error() != "*composite_test.failingBackend: boom" {
		t.Errorf("Download() error = %v, want the single backend error", err)
	}
}

func TestDownloadSucceedsAfterFailure(t *testing.T) {
	d := composite.New(quietLog(), &failingBackend{err: errors.New("boom")}, okBackend{})

	video, err := d.Download(t.Context(), "https://example.com", domain.PlatformThreads)
	if err != nil || video == nil {
		t.Fatalf("Download() = %v, %v; want the second backend's video", video, err)
	}
}
