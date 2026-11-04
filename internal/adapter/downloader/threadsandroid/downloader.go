package threadsandroid

import (
	"context"
	"log/slog"
	"os"

	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/dlutil"
	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
)

// Downloader implements domain.Downloader for Threads via the Android app API.
type Downloader struct {
	client *client
	log    *slog.Logger
}

// New creates the downloader. cookiePath returns the Netscape cookie file
// with the Threads session, or "" when none is configured.
func New(cookiePath func() string, log *slog.Logger) *Downloader {
	return &Downloader{client: newClient(cookiePath), log: log}
}

func (d *Downloader) Supports(p domain.Platform) bool {
	return p == domain.PlatformThreads
}

// DownloadMedia is not implemented; the composite downloader falls back to Download.
func (d *Downloader) DownloadMedia(_ context.Context, _ string) (*domain.MediaResult, error) {
	return nil, domain.ErrNotImplemented
}

func (d *Downloader) Download(ctx context.Context, url string) (*domain.Video, error) {
	d.log.Debug("extracting threads video via android api", "url", url)
	videos, err := d.client.extract(ctx, url)
	if err != nil {
		return nil, dlutil.Failure(err)
	}
	d.log.Debug("threads android api returned videos", "count", len(videos))

	video, err := dlutil.SaveToTemp("multiverse-threads-android-*", url, func(f *os.File) error {
		return d.client.downloadVideo(ctx, videos[0].URL, f)
	})
	if err != nil {
		return nil, err
	}
	video.Platform = domain.PlatformThreads
	video.Title = videos[0].Caption
	video.Channel = videos[0].Author
	return video, nil
}
