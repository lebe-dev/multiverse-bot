package ru.tinyops.android.multiverse.core.domain

import kotlinx.coroutines.flow.Flow

/** Appearance selected for the app. */
enum class ThemeMode(val value: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark"),
    ;

    companion object {
        fun fromValue(value: String): ThemeMode = entries.firstOrNull { it.value == value } ?: SYSTEM
    }
}

/** YouTube extraction backend. */
enum class YouTubeEngine(val value: String) {
    DEFAULT("default"),
    SAVEVIDS("savevids"),
    ;

    companion object {
        fun fromValue(value: String): YouTubeEngine = entries.firstOrNull { it.value == value } ?: DEFAULT
    }
}

/** Threads extraction backend. */
enum class ThreadsEngine(val value: String) {
    DEFAULT("default"),
    ANDROID("android"),
    LOVETHREADS("lovethreads"),
    ;

    companion object {
        fun fromValue(value: String): ThreadsEngine = entries.firstOrNull { it.value == value } ?: DEFAULT
    }
}

/** Update channel of the bundled yt-dlp package. */
enum class YtDlpChannel(val value: String) {
    STABLE("stable"),
    NIGHTLY("nightly"),
    ;

    companion object {
        fun fromValue(value: String): YtDlpChannel = entries.firstOrNull { it.value == value } ?: STABLE
    }
}

/** How the library opens videos for playback. */
enum class PlayerMode(val value: String) {
    BUILT_IN("built_in"),
    SYSTEM_CHOOSER("system_chooser"),
    ;

    companion object {
        fun fromValue(value: String): PlayerMode = entries.firstOrNull { it.value == value } ?: BUILT_IN
    }
}

/** Retention periods offered to the user, in days. */
enum class Retention(val days: Long) {
    DAYS_1(1),
    DAYS_3(3),
    DAYS_7(7),
    DAYS_14(14),
    DAYS_30(30),
    DAYS_90(90),
    ;

    companion object {
        val default: Retention = DAYS_30

        fun fromDays(days: Long): Retention = entries.firstOrNull { it.days == days } ?: default
    }
}

/** User preferences for appearance, downloads, watchers, storage, and updates. */
data class AppSettings(
    val defaultQuality: Quality = Quality.default,
    val playerMode: PlayerMode = PlayerMode.BUILT_IN,
    /** Shortest video that keeps a playback position, in milliseconds. */
    val resumePlaybackMinDurationMs: Long = DEFAULT_RESUME_PLAYBACK_MIN_DURATION_MS,
    val includeCaptionOnShare: Boolean = true,
    /** Removes the downloaded media from the library after sharing it from the share sheet. */
    val deleteAfterShare: Boolean = false,
    val wifiOnlyBackground: Boolean = false,
    val youtubeEngine: YouTubeEngine = YouTubeEngine.DEFAULT,
    val threadsEngine: ThreadsEngine = ThreadsEngine.DEFAULT,
    val browserUserAgent: String = DEFAULT_BROWSER_USER_AGENT,
    val instagramDownloadsEnabled: Boolean = true,
    val instagramWatchersEnabled: Boolean = false,
    val watchAutoDownload: Boolean = false,
    val watchYoutubeIntervalMinutes: Long = 15,
    val watchInstagramStoriesIntervalHours: Long = 24,
    val watchInstagramPostsIntervalHours: Long = 24,
    val retentionDays: Long = Retention.default.days,
    val maxCacheBytes: Long = DEFAULT_MAX_CACHE_BYTES,
    val autoUpdateEnabled: Boolean = false,
    val betaChannelEnabled: Boolean = false,
    val ytdlpUpdateChannel: YtDlpChannel = YtDlpChannel.STABLE,
    val sentryEnabled: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
) {
    companion object {
        const val DEFAULT_BROWSER_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        const val DEFAULT_MAX_CACHE_BYTES = 2L * 1024 * 1024 * 1024
        const val DEFAULT_RESUME_PLAYBACK_MIN_DURATION_MS = 60_000L
    }
}

/** Persists and observes [AppSettings]. */
interface SettingsRepository {
    val settings: Flow<AppSettings>

    suspend fun current(): AppSettings

    suspend fun update(settings: AppSettings)

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        update(transform(current()))
    }
}
