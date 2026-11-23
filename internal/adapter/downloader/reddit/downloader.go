package reddit

import (
	"context"
	"fmt"
	"log/slog"
	"os"
	"os/exec"
	"path/filepath"
	"sort"
	"sync"

	"golang.org/x/sync/errgroup"

	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/dlutil"
	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
)

type muxFunc func(ctx context.Context, videoPath, audioPath, outPath string) error
type hlsFunc func(ctx context.Context, hlsURL, outPath string) error

// Downloader implements domain.Downloader for Reddit posts and media links.
type Downloader struct {
	client     *client
	ffmpegPath string
	mux        muxFunc
	downloadHL hlsFunc
	log        *slog.Logger
}

func New(userAgent string, cookiePath func(ctx context.Context) string, log *slog.Logger) *Downloader {
	d := &Downloader{
		client:     newClient(userAgent, cookiePath),
		ffmpegPath: "ffmpeg",
		log:        log,
	}
	d.mux = d.muxWithFFmpeg
	d.downloadHL = d.downloadHLSWithFFmpeg
	return d
}

func (d *Downloader) Supports(p domain.Platform) bool {
	return p == domain.PlatformReddit
}

func (d *Downloader) Download(ctx context.Context, rawURL string) (*domain.Video, error) {
	res, err := d.DownloadMedia(ctx, rawURL)
	if err != nil {
		return nil, err
	}
	v := res.AsVideo()
	if v == nil {
		return nil, fmt.Errorf("%w: reddit returned empty media result", domain.ErrNoMedia)
	}
	return v, nil
}

func (d *Downloader) DownloadMedia(ctx context.Context, rawURL string) (*domain.MediaResult, error) {
	d.log.Debug("extracting reddit media", "url", rawURL)
	media, err := d.client.extract(ctx, rawURL)
	if err != nil {
		return nil, dlutil.Failure(err)
	}

	switch media.Kind {
	case mediaKindVideo:
		return d.downloadVideo(ctx, rawURL, media.Title, media.Video)
	case mediaKindItems:
		return d.downloadItems(ctx, rawURL, media.Title, media.Items)
	default:
		return nil, fmt.Errorf("%w: unsupported reddit media kind", domain.ErrNoMedia)
	}
}

func (d *Downloader) downloadVideo(ctx context.Context, sourceURL, title string, v *extractedVideo) (*domain.MediaResult, error) {
	tmpDir, err := os.MkdirTemp("", "multiverse-reddit-*")
	if err != nil {
		return nil, dlutil.Failure(err)
	}

	mediaType := domain.MediaVideo
	if v.IsGIF {
		mediaType = domain.MediaAnimation
	}

	outPath := filepath.Join(tmpDir, "video.mp4")

	// Primary path: DASH manifest provides exact resolution selection and audio track.
	if v.DASHURL != "" {
		if finalPath, size, dashErr := d.downloadFromDASH(ctx, v.DASHURL, tmpDir, outPath); dashErr == nil {
			return &domain.MediaResult{
				Items: []domain.MediaItem{{
					Type:     mediaType,
					FilePath: finalPath,
					Size:     size,
					URL:      v.DASHURL,
				}},
				Title:    title,
				Platform: domain.PlatformReddit,
				URL:      sourceURL,
			}, nil
		} else {
			d.log.Debug("reddit DASH download failed, trying fallback", "url", v.DASHURL, "error", dashErr)
		}
	}

	// Secondary path: HLS stream via ffmpeg (keeps audio when available).
	if v.HLSURL != "" {
		if hlsErr := d.downloadHL(ctx, v.HLSURL, outPath); hlsErr == nil {
			if info, statErr := os.Stat(outPath); statErr == nil && info.Size() > 0 {
				return &domain.MediaResult{
					Items: []domain.MediaItem{{
						Type:     mediaType,
						FilePath: outPath,
						Size:     info.Size(),
						URL:      v.HLSURL,
					}},
					Title:    title,
					Platform: domain.PlatformReddit,
					URL:      sourceURL,
				}, nil
			}
		} else {
			d.log.Debug("reddit HLS download failed, trying fallback_url", "url", v.HLSURL, "error", hlsErr)
		}
	}

	// Last resort: direct fallback_url (usually video-only).
	if v.FallbackURL != "" {
		if size, dlErr := d.client.downloadToPath(ctx, v.FallbackURL, outPath); dlErr == nil {
			return &domain.MediaResult{
				Items: []domain.MediaItem{{
					Type:     mediaType,
					FilePath: outPath,
					Size:     size,
					URL:      v.FallbackURL,
				}},
				Title:    title,
				Platform: domain.PlatformReddit,
				URL:      sourceURL,
			}, nil
		}
	}

	_ = os.RemoveAll(tmpDir)
	return nil, dlutil.Failure(fmt.Errorf("reddit: all video stream attempts failed"))
}

func (d *Downloader) downloadFromDASH(ctx context.Context, dashURL, tmpDir, outPath string) (string, int64, error) {
	manifestData, err := d.client.fetchManifest(ctx, dashURL)
	if err != nil {
		return "", 0, fmt.Errorf("fetch DASH manifest: %w", err)
	}

	videoURL, audioURL, err := parseDASHManifest(manifestData, dashURL, defaultMaxVideoRes)
	if err != nil {
		return "", 0, err
	}

	rawVideoPath := filepath.Join(tmpDir, "track_video.mp4")
	videoSize, err := d.client.downloadToPath(ctx, videoURL, rawVideoPath)
	if err != nil {
		return "", 0, fmt.Errorf("download video track: %w", err)
	}

	rawAudioPath := ""
	if audioURL != "" {
		candidateAudio := filepath.Join(tmpDir, "track_audio.mp4")
		if _, audioErr := d.client.downloadToPath(ctx, audioURL, candidateAudio); audioErr == nil {
			rawAudioPath = candidateAudio
		} else {
			d.log.Debug("reddit audio track unavailable, continuing with video only", "url", audioURL, "error", audioErr)
		}
	}

	if err := d.mux(ctx, rawVideoPath, rawAudioPath, outPath); err != nil {
		// If audio was present and muxing failed, report error so HLS/yt-dlp can retry with audio.
		if rawAudioPath != "" {
			_ = os.Remove(rawVideoPath)
			_ = os.Remove(rawAudioPath)
			return "", 0, fmt.Errorf("mux video and audio: %w", err)
		}
		// Video-only: fall back to raw downloaded MP4 if remuxing failed.
		if renameErr := os.Rename(rawVideoPath, outPath); renameErr != nil {
			return "", 0, fmt.Errorf("remux failed (%w) and rename failed (%v)", err, renameErr)
		}
		return outPath, videoSize, nil
	}

	_ = os.Remove(rawVideoPath)
	if rawAudioPath != "" {
		_ = os.Remove(rawAudioPath)
	}

	info, err := os.Stat(outPath)
	if err != nil {
		return "", 0, err
	}
	return outPath, info.Size(), nil
}

func (d *Downloader) downloadItems(ctx context.Context, sourceURL, title string, items []extractedItem) (*domain.MediaResult, error) {
	if len(items) == 0 {
		return nil, fmt.Errorf("%w: reddit post has no media items", domain.ErrNoMedia)
	}

	tmpDir, err := os.MkdirTemp("", "multiverse-reddit-*")
	if err != nil {
		return nil, dlutil.Failure(err)
	}

	type indexedItem struct {
		index int
		item  domain.MediaItem
	}

	g, gctx := errgroup.WithContext(ctx)
	g.SetLimit(4)

	var (
		mu         sync.Mutex
		downloaded []indexedItem
	)

	for i, it := range items {
		i, it := i, it
		g.Go(func() error {
			if gctx.Err() != nil {
				return nil
			}
			ext := it.Ext
			if ext == "" {
				ext = ".jpg"
			}
			filePath := filepath.Join(tmpDir, fmt.Sprintf("item_%d%s", i, ext))
			size, dlErr := d.client.downloadToPath(gctx, it.URL, filePath)
			if dlErr != nil {
				d.log.Warn("reddit media item download failed", "index", i, "error", dlErr)
				return nil
			}
			mu.Lock()
			downloaded = append(downloaded, indexedItem{
				index: i,
				item: domain.MediaItem{
					Type:     it.Type,
					FilePath: filePath,
					Size:     size,
					URL:      it.URL,
				},
			})
			mu.Unlock()
			return nil
		})
	}

	_ = g.Wait()

	if len(downloaded) == 0 {
		_ = os.RemoveAll(tmpDir)
		return nil, dlutil.Failure(fmt.Errorf("reddit: all media items failed to download"))
	}

	sort.Slice(downloaded, func(i, j int) bool {
		return downloaded[i].index < downloaded[j].index
	})

	mediaItems := make([]domain.MediaItem, 0, len(downloaded))
	for _, entry := range downloaded {
		mediaItems = append(mediaItems, entry.item)
	}

	return &domain.MediaResult{
		Items:    mediaItems,
		Title:    title,
		Platform: domain.PlatformReddit,
		URL:      sourceURL,
	}, nil
}

func (d *Downloader) muxWithFFmpeg(ctx context.Context, videoPath, audioPath, outPath string) error {
	args := []string{"-y", "-loglevel", "error", "-i", videoPath}
	if audioPath != "" {
		args = append(args, "-i", audioPath, "-map", "0:v:0", "-map", "1:a:0")
	}
	args = append(args, "-c", "copy", "-movflags", "+faststart", outPath)

	out, err := exec.CommandContext(ctx, d.ffmpegPath, args...).CombinedOutput()
	if err != nil {
		return fmt.Errorf("ffmpeg mux: %w: %s", err, string(out))
	}
	return nil
}

func (d *Downloader) downloadHLSWithFFmpeg(ctx context.Context, hlsURL, outPath string) error {
	args := []string{
		"-y", "-loglevel", "error",
		"-user_agent", d.client.userAgent,
		"-i", hlsURL,
		"-c", "copy",
		"-movflags", "+faststart",
		outPath,
	}
	out, err := exec.CommandContext(ctx, d.ffmpegPath, args...).CombinedOutput()
	if err != nil {
		return fmt.Errorf("ffmpeg hls: %w: %s", err, string(out))
	}
	return nil
}
