# Architecture

Multiverse Bot follows clean architecture with three layers: `internal/domain`, `internal/usecase`, and `internal/adapter`, wired together in `cmd/bot/main.go`.

## Layers

```
cmd/bot/main.go          # Dependency wiring, lifecycle, graceful shutdown
internal/
  domain/                # Pure interfaces, entities, sentinel errors, context keys
  usecase/               # Business logic (VideoService, watchers, TransferService)
  adapter/               # External integrations implementing domain interfaces
    config/              # Environment variable configuration loader
    cookies/             # SQLite-backed cookie manager (global and per-chat)
    detector/            # Regex-based URL to Platform detector
    dlutil/              # Shared download helpers and error classification
    downloader/          # Platform downloaders and composite fan-out
    gdrive/              # Google Drive OAuth2 Device Flow and uploader
    observability/       # Sentry initialization and slog error-forwarding handler
    plugin/              # External HTTP plugin config, registry, and executor
    probe/               # ffprobe media metadata helper
    store/sqlite/        # SQLite persistence (subscriptions, seen items, cookies)
    telegram/            # telebot.v4 bot, handlers, middleware, notifiers
    threadsurl/          # Threads URL canonicalization (/share/, injected_media_ids)
    watcher/             # Platform pollers (YouTube RSS, Instagram stories/posts)
```

Adapters depend only on `internal/domain` and never import each other.

## Domain (`internal/domain`)

Core abstractions:

- `Platform`: `YouTube`, `Instagram`, `Twitter`, `Threads`, `Giphy`, `Reddit`, `Unknown`.
- `PlatformDetector`: maps a URL to a `Platform`.
- `Downloader` / `CompositeDownloader`: `Supports(Platform)` and `Download` / `DownloadMedia` returning `*Video` or `*MediaResult` (`MediaVideo`, `MediaPhoto`, `MediaAnimation`).
- `QualityDownloader`: `ListFormats` and `DownloadFormat` for interactive quality/audio selection (implemented by `ytdlp`).
- `CookieStore`: persists global platform cookies and per-chat cookies (`ChatCookieKey`).
- `DriveManager`: per-user OAuth2 Device Flow and file upload.
- `PluginRegistry`: resolves plugin commands, URL patterns, and callbacks.
- Sentinel errors: `ErrContentUnavailable` (deleted, private, login-only), `ErrNoMedia` (text- or photo-only post), `ErrDownloadFailed`, `ErrVideoTooLarge`, `ErrUnsupportedPlatform`.

## Use Cases (`internal/usecase`)

- `VideoService`: detects platform, delegates download to `CompositeDownloader`, returns media items with a cleanup callback that deletes temporary directories after sending.
- `WatchService`: polls YouTube RSS feeds on `WATCH_POLL_INTERVAL` and notifies subscribed users (notification with Download button or immediate auto-download).
- `StoryWatchService` / `PostWatchService`: poll Instagram stories and posts on their configured intervals when `INSTAGRAM_FEATURES_ENABLED=true`.
- `TransferService`: exports and imports user subscriptions across YouTube and Instagram watchers.

## Downloaders (`internal/adapter/downloader`)

`composite.Downloader` iterates registered backends in order until one succeeds for the detected platform:

1. **Threads** (selected via `THREADS_ENGINE`):
   - `default`: `threads` (direct scraping with uTLS Chrome TLS fingerprint).
   - `lovethreads`: `lovethreads` (lovethreads.net proxy).
   - `android`: `threadsandroid` (Android app private API on `i.instagram.com`, requires `threads` cookies), falling back to `threads`.
   - `threadsurl` canonicalizes `/share/` redirects and `/?injected_media_ids=[...]` links before downloading.
   - When the post and embed pages have no inline video, the direct scraper reads a link attachment from the embed page, unwraps Meta redirect URLs, and delegates Instagram targets to the composite downloader, preserving the Threads platform and original URL.
2. **GIPHY** (`giphy`): extracts the GIF ID from GIPHY URLs and fetches the MP4 rendition (with GIF fallback) as `MediaAnimation`.
3. **Reddit** (`reddit`): extracts Reddit post media, muxes video/audio streams with `ffmpeg`, and uses per-chat Reddit cookies when configured.
4. **YouTube** (selected via `YOUTUBE_ENGINE`):
   - `savevids`: `savevids` (vidssave.com API), registered before `ytdlp` when selected.
   - `default`: `ytdlp` (`yt-dlp` CLI wrapper with width+height format caps and cookie file support).
5. **Fallback** (`ytdlp`, then `cobalt`): `ytdlp` handles YouTube, Reddit, and Instagram; `cobalt` serves as the final fallback (including Instagram and Twitter/X).

When all matching backends fail, `composite.Downloader` combines all backend error messages and preserves the error class (`errors.Is`) from the first definitive answer (`ErrContentUnavailable` or `ErrNoMedia`), or from the last backend otherwise.

## Cookies and Storage

- **SQLite** (`internal/adapter/store/sqlite`): stores YouTube/Instagram watcher subscriptions, seen story/post IDs, and Netscape-format cookies (global for `youtube`, `instagram`, `threads`; per-chat for `reddit`).
- **CookieManager** (`internal/adapter/cookies`): materializes cookies from SQLite to temporary files on disk at startup and updates them when admins or users upload or delete cookies via Telegram commands.
- **JSON files**: per-user quality/caption settings (`SETTINGS_FILE`), Google Drive OAuth tokens (`DRIVE_TOKENS_FILE`), and admin username-to-chat-ID mappings (`ADMIN_CHATS_FILE`).

## Telegram Layer (`internal/adapter/telegram`)

- Built on `gopkg.in/telebot.v4` with an optional second client (`localBot`) pointing to `LOCAL_BOT_API_URL` for sending files above the standard 50 MB limit (up to 2 GB).
- Middleware enforces `ALLOWED_USERS` (when non-empty) and recovers handler panics (`recoverMiddleware`). Background goroutines spawned from handlers use `goSafe`.
- Routing priority for incoming messages: built-in commands -> plugin commands -> built-in URL platforms -> plugin URL patterns -> unsupported platform reply.
- Handlers classify `ErrContentUnavailable` and `ErrNoMedia` as warnings with user-facing messages so only unexpected failures reach Sentry.

## Observability

- Structured JSON logging via `log/slog`.
- When `SENTRY_DSN` is set, `observability.SlogHandler` forwards `slog.LevelError` records to Sentry on cloned hubs (to isolate concurrent request scopes).
- Panics in handlers and background goroutines are recovered and reported before exit/recovery.
