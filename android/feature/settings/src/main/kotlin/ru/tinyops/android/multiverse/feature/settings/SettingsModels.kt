package ru.tinyops.android.multiverse.feature.settings

import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.DiagnosticLogEntry
import ru.tinyops.android.multiverse.core.domain.ImportResult
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.PlayerMode
import ru.tinyops.android.multiverse.core.domain.Quality
import ru.tinyops.android.multiverse.core.domain.ThemeMode
import ru.tinyops.android.multiverse.core.domain.ThreadsEngine
import ru.tinyops.android.multiverse.core.domain.YouTubeEngine
import java.time.Instant

/** One-off feedback of a settings action. */
sealed interface SettingsMessage {
    data object CookiesSaved : SettingsMessage

    data object CookiesDeleted : SettingsMessage

    data object CookieInvalid : SettingsMessage

    data object CookieImportFailed : SettingsMessage

    data class Cleaned(
        val removed: Int,
    ) : SettingsMessage

    data class Cleared(
        val removed: Int,
    ) : SettingsMessage

    data class RetentionUpdated(
        val recalculated: Int,
    ) : SettingsMessage

    data class YtdlpUpdated(
        val version: String?,
    ) : SettingsMessage

    data object YtdlpFailed : SettingsMessage

    data object BackupExported : SettingsMessage

    data object BackupExportFailed : SettingsMessage

    data object BackupImportFailed : SettingsMessage
}

/** Cookie status row of the Settings screen. */
data class CookiePlatformStatus(
    val platform: Platform,
    val updatedAt: Instant?,
    val expired: Boolean = false,
)

/**
 * Request to open the Engines subpage and briefly highlight the cookie row of [platform].
 * [nonce] makes repeated requests for the same platform distinct.
 */
data class CookieHighlightRequest(
    val platform: Platform,
    val nonce: Int,
)

/** Snapshot rendered by the Settings screen. */
data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val cookies: List<CookiePlatformStatus> = defaultCookieStatuses(),
    val usedBytes: Long = 0,
    val ytdlpVersion: String? = null,
    val ytdlpBusy: Boolean = false,
    val busy: Boolean = false,
    val importResult: ImportResult? = null,
    val message: SettingsMessage? = null,
    val recentLogs: List<DiagnosticLogEntry> = emptyList(),
) {
    /** Cookie rows visible for the current Instagram toggle. */
    val visibleCookies: List<CookiePlatformStatus>
        get() =
            cookies.filter { status ->
                status.platform != Platform.INSTAGRAM ||
                    settings.instagramDownloadsEnabled ||
                    settings.instagramWatchersEnabled
            }
}

/** Callbacks of the Settings screen. */
data class SettingsCallbacks(
    val onThemeMode: (ThemeMode) -> Unit = {},
    val onDefaultQuality: (Quality) -> Unit = {},
    val onPlayerMode: (PlayerMode) -> Unit = {},
    val onResumePlaybackMinDuration: (Long) -> Unit = {},
    val onIncludeCaption: (Boolean) -> Unit = {},
    val onWifiOnly: (Boolean) -> Unit = {},
    val onYoutubeEngine: (YouTubeEngine) -> Unit = {},
    val onThreadsEngine: (ThreadsEngine) -> Unit = {},
    val onBrowserUserAgent: (String) -> Unit = {},
    val onInstagramDownloads: (Boolean) -> Unit = {},
    val onInstagramWatchers: (Boolean) -> Unit = {},
    val onWatchAutoDownload: (Boolean) -> Unit = {},
    val onYoutubeInterval: (Long) -> Unit = {},
    val onStoriesInterval: (Long) -> Unit = {},
    val onPostsInterval: (Long) -> Unit = {},
    val onBatteryOptimization: () -> Unit = {},
    val onRetentionChange: (Long, Boolean) -> Unit = { _, _ -> },
    val onMaxCacheBytes: (Long) -> Unit = {},
    val onCleanExpired: () -> Unit = {},
    val onClearUnpinned: () -> Unit = {},
    val onCookieImport: (Platform) -> Unit = {},
    val onCookiePaste: (Platform, String) -> Unit = { _, _ -> },
    val onCookieDelete: (Platform) -> Unit = {},
    val onExportBackup: () -> Unit = {},
    val onImportBackup: () -> Unit = {},
    val onAutoUpdate: (Boolean) -> Unit = {},
    val onBetaChannel: (Boolean) -> Unit = {},
    val onCheckUpdates: () -> Unit = {},
    val onUpdateYtdlp: () -> Unit = {},
    val onSentryEnabled: (Boolean) -> Unit = {},
    val onCopyDiagnostics: () -> Unit = {},
    val onShareDiagnostics: () -> Unit = {},
)

/** Stable semantics tags used by the Compose tests. */
object SettingsTestTags {
    const val LIST: String = "settings_list"
    const val INSTAGRAM_DOWNLOADS: String = "settings_toggle_instagram_downloads"
    const val INSTAGRAM_WATCHERS: String = "settings_toggle_instagram_watchers"
    const val AUTO_UPDATE: String = "settings_toggle_auto_update"
    const val BETA_CHANNEL: String = "settings_toggle_beta_channel"
    const val WATCH_AUTO_DOWNLOAD: String = "settings_toggle_watch_auto_download"
    const val SENTRY: String = "settings_toggle_sentry"
    const val INCLUDE_CAPTION: String = "settings_toggle_include_caption"
    const val WIFI_ONLY: String = "settings_toggle_wifi_only"
    const val YTDLP_CHANNEL: String = "settings_ytdlp_channel"
    const val HUB_DOWNLOADS: String = "settings_hub_downloads"
    const val HUB_ENGINES: String = "settings_hub_engines"
    const val HUB_STORAGE: String = "settings_hub_storage"
    const val HUB_SYSTEM: String = "settings_hub_system"
    const val SUBPAGE_BACK: String = "settings_subpage_back"
    const val RESUME_PLAYBACK: String = "settings_resume_playback"

    fun quality(quality: Quality): String = "settings_quality_${quality.apiValue}"

    fun player(mode: PlayerMode): String = "settings_player_${mode.value}"

    fun theme(mode: ThemeMode): String = "settings_theme_${mode.value}"

    fun retention(days: Long): String = "settings_retention_$days"

    fun cookie(platform: Platform): String = "settings_cookie_${platform.key}"
}

/** Cookie platforms rendered by the Settings screen, in display order. */
val cookiePlatforms: List<Platform> =
    listOf(Platform.YOUTUBE, Platform.REDDIT, Platform.THREADS, Platform.INSTAGRAM)

fun defaultCookieStatuses(): List<CookiePlatformStatus> = cookiePlatforms.map { CookiePlatformStatus(it, null) }

/** Retention preset labels in display order. */
val retentionDays: List<Long> = listOf(1, 3, 7, 14, 30, 90)

/** Cache quota presets in bytes. */
val cacheQuotaBytes: List<Long> = listOf(1L, 2L, 4L, 8L).map { it * 1024 * 1024 * 1024 }

/** Shortest videos that keep a playback position, in milliseconds. */
val resumePlaybackDurations: List<Long> = listOf(30_000L, 60_000L, 180_000L, 300_000L, 600_000L, 1_800_000L)
