package main

import (
	"context"
	"errors"
	"log/slog"
	"os"
	"os/signal"
	"path/filepath"
	"syscall"

	"golang.org/x/sync/errgroup"

	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/config"
	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/cookies"
	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/detector"
	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/downloader/cobalt"
	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/downloader/composite"
	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/downloader/giphy"
	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/downloader/lovethreads"
	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/downloader/reddit"
	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/downloader/savevids"
	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/downloader/threads"
	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/downloader/threadsandroid"
	ytdlpdl "gitlab.com/tiny-services/multiverse-bot/internal/adapter/downloader/ytdlp"
	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/gdrive"
	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/observability"
	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/plugin"
	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/store/sqlite"
	"gitlab.com/tiny-services/multiverse-bot/internal/adapter/telegram"
	instagramwatcher "gitlab.com/tiny-services/multiverse-bot/internal/adapter/watcher/instagram"
	youtubewatcher "gitlab.com/tiny-services/multiverse-bot/internal/adapter/watcher/youtube"
	"gitlab.com/tiny-services/multiverse-bot/internal/domain"
	"gitlab.com/tiny-services/multiverse-bot/internal/usecase"
)

// Version and Build are injected at build time via -ldflags "-X main.Version=... -X main.Build=...".
// Version is read from the VERSION-BOT file, Build is the short git commit hash.
var (
	Version = "dev"
	Build   = "unknown"
)

func main() {
	// Bootstrap logger for failures that happen before the configured logger is
	// ready. It keeps early startup errors in the same JSON shape as the rest of
	// the log, where the default logger would print plain text.
	bootstrap := slog.New(slog.NewJSONHandler(os.Stdout, nil))

	cfg, err := config.Load()
	if err != nil {
		bootstrap.Error("failed to load config", "error", err)
		os.Exit(1)
	}

	// ── Sentry error reporting ────────────────────────────────────────────────
	// Init before the logger so the slog handler can forward errors.
	flushSentry, err := observability.InitSentry(observability.SentryOptions{
		DSN:         cfg.SentryDSN,
		Environment: cfg.SentryEnvironment,
		Release:     "multiverse-bot@" + Version,
	})
	if err != nil {
		bootstrap.Error("failed to init sentry", "error", err)
		os.Exit(1)
	}
	defer flushSentry()

	var logHandler slog.Handler = slog.NewJSONHandler(os.Stdout, &slog.HandlerOptions{
		Level: cfg.LogLevel,
	})
	if cfg.SentryDSN != "" {
		logHandler = observability.NewSlogHandler(logHandler)
	}
	log := slog.New(logHandler)

	// fatal logs the error and exits. os.Exit skips deferred calls, so the
	// Sentry buffer is flushed explicitly or the event would be lost.
	fatal := func(msg string, args ...any) {
		log.Error(msg, args...)
		flushSentry()
		os.Exit(1)
	}

	log.Info("starting multiverse-bot",
		"version", Version,
		"build", Build,
		"tg_limit_mb", cfg.TGLimit/(1024*1024),
		"debug", cfg.Debug,
	)

	// ── Startup cleanup ───────────────────────────────────────────────────────
	for _, pattern := range []string{"/tmp/multiverse-ytdlp-*", "/tmp/multiverse-reddit-*"} {
		if stray, err := filepath.Glob(pattern); err == nil {
			for _, dir := range stray {
				if rmErr := os.RemoveAll(dir); rmErr == nil {
					log.Info("cleaned stray temp dir", "path", dir)
				} else {
					log.Warn("failed to remove stray temp dir", "path", dir, "error", rmErr)
				}
			}
		}
	}

	// ── Database ──────────────────────────────────────────────────────────────
	store, err := sqlite.New(cfg.SQLitePath)
	if err != nil {
		fatal("failed to open sqlite", "error", err)
	}
	defer func() { _ = store.Close() }()

	// ── Cookie Manager ────────────────────────────────────────────────────────
	cookieMgr := cookies.NewManager(store)
	if err := cookieMgr.Materialize(context.Background()); err != nil {
		fatal("failed to materialize cookies", "error", err)
	}
	defer cookieMgr.Cleanup()

	det := detector.New()

	var igCookiePath func() string
	if cfg.InstagramFeaturesEnabled {
		igCookiePath = func() string { return cookieMgr.CookieFilePath("instagram") }
	}
	ytCookiePath := func() string { return cookieMgr.CookieFilePath("youtube") }
	redditCookiePath := func(ctx context.Context) string {
		if chatID, ok := domain.ChatIDFromContext(ctx); ok {
			return cookieMgr.ChatCookieFilePath(chatID, "reddit")
		}
		return ""
	}
	ytdlpCookiePath := func(ctx context.Context, url string) string {
		switch det.Detect(url) {
		case domain.PlatformReddit:
			return redditCookiePath(ctx)
		case domain.PlatformInstagram:
			if cfg.InstagramFeaturesEnabled {
				return cookieMgr.CookieFilePath("instagram")
			}
			return ""
		case domain.PlatformYouTube:
			return cookieMgr.CookieFilePath("youtube")
		default:
			return ""
		}
	}

	// ── Downloaders ───────────────────────────────────────────────────────────
	redditDownloader := reddit.New(cfg.BrowserUserAgent, redditCookiePath, log)
	ytdlpDownloader := ytdlpdl.New(cfg.YtdlpPath, ytdlpCookiePath, log)
	cobaltDownloader := cobalt.New(cfg.CobaltAPIURL, log)

	var threadsDownloaders []domain.Downloader
	var threadsDirect *threads.Downloader
	switch cfg.ThreadsEngine {
	case "lovethreads":
		threadsDownloaders = []domain.Downloader{lovethreads.New(log)}
		log.Info("threads engine: lovethreads")
	case "android":
		// The direct scraper is the fallback when the session is missing or rejected.
		threadsCookiePath := func() string { return cookieMgr.CookieFilePath("threads") }
		threadsDirect = threads.New(cfg.BrowserUserAgent, log)
		threadsDownloaders = []domain.Downloader{
			threadsandroid.New(threadsCookiePath, log),
			threadsDirect,
		}
		log.Info("threads engine: android (falls back to direct)")
	default:
		threadsDirect = threads.New(cfg.BrowserUserAgent, log)
		threadsDownloaders = []domain.Downloader{threadsDirect}
		log.Info("threads engine: default (direct)")
	}

	var youtubeDownloader domain.Downloader
	switch cfg.YouTubeEngine {
	case "savevids":
		youtubeDownloader = savevids.New(cfg.TGLimit, log)
		log.Info("youtube engine: savevids")
	default:
		log.Info("youtube engine: yt-dlp")
	}

	backends := append(threadsDownloaders, giphy.New(log), redditDownloader)
	if youtubeDownloader != nil {
		backends = append(backends, youtubeDownloader)
	}
	backends = append(backends, ytdlpDownloader, cobaltDownloader)
	comp := composite.New(log, backends...)
	if threadsDirect != nil {
		threadsDirect.SetLinkedDownloader(func(ctx context.Context, linkedURL string) (*domain.Video, error) {
			if det.Detect(linkedURL) != domain.PlatformInstagram {
				return nil, domain.ErrNoMedia
			}
			return comp.Download(ctx, linkedURL, domain.PlatformInstagram)
		})
	}

	svc := usecase.NewVideoService(det, comp, log, cfg.TGLimit)

	// ── Bot ───────────────────────────────────────────────────────────────────
	bot, err := telegram.New(cfg.TelegramToken, svc, log)
	if err != nil {
		fatal("failed to create bot", "error", err)
	}

	// ── Bot configuration ─────────────────────────────────────────────────────
	// Must happen before creating notifiers — they capture tgLimit and localBot.
	bot.SetConfig(Version, cfg.TGLimit, cookieMgr, cfg.Debug)
	bot.SetInstagramEnabled(cfg.InstagramFeaturesEnabled)
	bot.SetQualityDownloader(ytdlpDownloader)
	bot.SetAdminUsers(cfg.AdminUsers)
	bot.SetAdminChatStore(telegram.NewAdminChatStore(cfg.AdminChatsFile, log))
	bot.SetSettings(telegram.NewSettingsStore(cfg.SettingsFile, log))

	if cfg.LocalBotAPIURL != "" {
		if err := bot.SetLocalBotAPI(cfg.LocalBotAPIURL); err != nil {
			log.Error("failed to configure local bot API", "error", err)
		} else {
			log.Info("local bot API enabled", "url", cfg.LocalBotAPIURL)
		}
	}

	// ── Per-user OAuth2 for Google Drive (Device Flow) ────────────────────────
	if cfg.GoogleClientID != "" && cfg.GoogleClientSecret != "" {
		tokenStore := gdrive.NewTokenStore(cfg.DriveTokensFile, log)
		driveMgr := gdrive.NewManager(cfg.GoogleClientID, cfg.GoogleClientSecret, tokenStore, log)
		bot.SetDrive(driveMgr)
		log.Info("google drive OAuth enabled (device flow)")
	}

	// ── Plugins ──────────────────────────────────────────────────────────────
	if cfg.PluginsConfig != "" {
		registry, err := plugin.LoadRegistry(cfg.PluginsConfig, log)
		if err != nil {
			log.Error("failed to load plugins", "error", err)
		} else {
			bot.SetPlugins(registry)
			log.Info("plugins loaded", "count", len(registry.AllManifests()))
		}
	}

	// ── Watcher ───────────────────────────────────────────────────────────────
	feedFetcher := youtubewatcher.NewFeedFetcher()
	channelResolver := youtubewatcher.NewResolver(cfg.YtdlpPath, ytCookiePath)

	var notifier domain.Notifier
	if cfg.WatchAutoDownload {
		notifier = bot.NewAutoDownloadNotifier(log)
		log.Info("watch auto-download enabled")
	} else {
		notifier = bot.NewNotifier(log)
	}

	watchSvc := usecase.NewWatchService(
		store, feedFetcher, channelResolver, notifier, log,
		cfg.WatchPollInterval, cfg.WatchMaxSubs, cfg.WatchMaxChannelsTotal,
	)

	// ── Instagram Watchers ──────────────────────────────────────────────────
	var storyWatchSvc *usecase.StoryWatchService
	var postWatchSvc *usecase.PostWatchService
	var igFetcher domain.StoryFetcher
	var igPostFetcher domain.PostFetcher

	if cfg.InstagramFeaturesEnabled {
		igFetcher = instagramwatcher.NewFetcher(cfg.YtdlpPath, igCookiePath, log)
		igResolver := instagramwatcher.NewResolver(cfg.YtdlpPath, igCookiePath, log)
		storyNotifier := bot.NewStoryNotifier(log)

		storyWatchSvc = usecase.NewStoryWatchService(
			store, igFetcher, igResolver, storyNotifier, log,
			cfg.WatchInstagramPollInterval, cfg.WatchMaxSubs, cfg.WatchMaxChannelsTotal,
		)
		igAPIClient := instagramwatcher.NewAPIClient(igCookiePath, log)
		storyWatchSvc.SetMetadataEnricher(igAPIClient)

		igPostFetcher = instagramwatcher.NewPostFetcher(cfg.YtdlpPath, igCookiePath, log)
		postNotifier := bot.NewPostNotifier(log)

		postWatchSvc = usecase.NewPostWatchService(
			store, igPostFetcher, igResolver, postNotifier, log,
			cfg.WatchInstagramPostsPollInterval, cfg.WatchMaxSubs, cfg.WatchMaxChannelsTotal,
		)

		log.Info("instagram features enabled")
	} else {
		det.DisablePlatform(domain.PlatformInstagram)
		log.Info("instagram features disabled")
	}

	// ── Transfer (export/import) ─────────────────────────────────────────
	transferSvc := usecase.NewTransferService(store, store, store, feedFetcher, igFetcher, igPostFetcher, log)

	bot.RegisterHandlers(cfg.AllowedUsers)
	bot.RegisterWatchHandlers(watchSvc)
	if storyWatchSvc != nil {
		bot.RegisterStoryWatchHandlers(storyWatchSvc)
	}
	if postWatchSvc != nil {
		bot.RegisterPostWatchHandlers(postWatchSvc)
	}
	bot.RegisterTransferHandlers(transferSvc)

	// ── Run ───────────────────────────────────────────────────────────────────
	ctx, stop := signal.NotifyContext(context.Background(), syscall.SIGINT, syscall.SIGTERM)
	defer stop()

	g, gCtx := errgroup.WithContext(ctx)
	g.Go(func() error {
		defer observability.RecoverAndReport(log)
		return watchSvc.Run(gCtx)
	})
	if storyWatchSvc != nil {
		g.Go(func() error {
			defer observability.RecoverAndReport(log)
			return storyWatchSvc.Run(gCtx)
		})
	}
	if postWatchSvc != nil {
		g.Go(func() error {
			defer observability.RecoverAndReport(log)
			return postWatchSvc.Run(gCtx)
		})
	}

	go func() {
		defer observability.RecoverAndReport(log)
		log.Info("bot started")
		bot.NotifyAdminsStarted(Version)
		bot.Start()
	}()

	<-ctx.Done()
	log.Info("shutting down")
	bot.Stop()

	if err := g.Wait(); err != nil && !errors.Is(err, context.Canceled) {
		log.Error("watcher stopped with error", "error", err)
	}
}
