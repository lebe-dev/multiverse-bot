package lovethreads

import (
	"context"
	"fmt"
	"log/slog"
	"os"

	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/dlutil"
	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/threadsurl"
	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
)

// Downloader implements domain.Downloader for Threads posts
// using the lovethreads.net proxy service.
type Downloader struct {
	client *client
	log    *slog.Logger
}

func New(log *slog.Logger) *Downloader {
	return &Downloader{client: newClient(), log: log}
}

func (d *Downloader) Supports(p domain.Platform) bool {
	return p == domain.PlatformThreads
}

// DownloadMedia is not implemented for lovethreads; composite downloader will fall back to Download.
func (d *Downloader) DownloadMedia(_ context.Context, _ string) (*domain.MediaResult, error) {
	return nil, domain.ErrNotImplemented
}

func (d *Downloader) Download(ctx context.Context, url string) (*domain.Video, error) {
	// lovethreads.net rejects /share/ links and app-style root links, so the
	// URL has to be canonicalized (and possibly redirect-resolved) first.
	postURL, err := threadsurl.Resolve(ctx, d.client.httpClient, "", url)
	if err != nil {
		return nil, dlutil.Failure(fmt.Errorf("resolve threads URL: %w", err))
	}

	d.log.Debug("extracting lovethreads video", "url", postURL)
	urls, err := d.client.extractVideoURLs(ctx, postURL)
	if err != nil {
		return nil, dlutil.Failure(fmt.Errorf("extract video from %s: %w", postURL, err))
	}
	if len(urls) == 0 {
		return nil, fmt.Errorf("%w: lovethreads.net returned no video for %s", domain.ErrNoMedia, postURL)
	}
	d.log.Debug("lovethreads extracted video URLs", "count", len(urls))

	d.log.Debug("downloading lovethreads video")
	return dlutil.SaveToTemp("multiverse-lovethreads-*", url, func(f *os.File) error {
		return d.client.downloadVideo(ctx, urls[0], f)
	})
}
