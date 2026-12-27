package threads

import (
	"context"
	"fmt"
	"log/slog"
	"os"

	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/dlutil"
	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
)

// Downloader implements domain.Downloader for Threads posts.
// It extracts the video URL from Threads SSR data and downloads the file.
type Downloader struct {
	client           *client
	log              *slog.Logger
	linkedDownloader func(ctx context.Context, url string) (*domain.Video, error)
}

func New(userAgent string, log *slog.Logger) *Downloader {
	return &Downloader{client: newClient(userAgent), log: log}
}

// SetLinkedDownloader configures a fallback downloader for Threads posts whose
// embed page wraps an external media link instead of an inline video.
func (d *Downloader) SetLinkedDownloader(fn func(ctx context.Context, url string) (*domain.Video, error)) {
	d.linkedDownloader = fn
}

func (d *Downloader) Supports(p domain.Platform) bool {
	return p == domain.PlatformThreads
}

// DownloadMedia is not implemented for threads; composite downloader will fall back to Download.
func (d *Downloader) DownloadMedia(_ context.Context, _ string) (*domain.MediaResult, error) {
	return nil, domain.ErrNotImplemented
}

func (d *Downloader) Download(ctx context.Context, url string) (*domain.Video, error) {
	d.log.Debug("extracting threads video", "url", url)
	videos, linkedURL, err := d.client.extract(ctx, url)
	if err != nil {
		return nil, dlutil.Failure(err)
	}
	if len(videos) == 0 && linkedURL != "" {
		if d.linkedDownloader == nil {
			return nil, fmt.Errorf("%w: threads post links to external media: %s", domain.ErrNoMedia, linkedURL)
		}
		d.log.Debug("threads post links to external media", "url", url, "linked_url", linkedURL)
		video, err := d.linkedDownloader(ctx, linkedURL)
		if err != nil {
			return nil, dlutil.Failure(err)
		}
		video.Platform = domain.PlatformThreads
		video.URL = url
		return video, nil
	}
	if len(videos) == 0 {
		return nil, fmt.Errorf("%w: threads returned an empty video list", domain.ErrNoMedia)
	}
	d.log.Debug("threads extracted videos", "count", len(videos))

	d.log.Debug("downloading threads video")
	return dlutil.SaveToTemp("multiverse-threads-*", url, func(f *os.File) error {
		return d.client.downloadVideo(ctx, videos[0].URL, f)
	})
}
