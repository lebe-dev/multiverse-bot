package ru.tinyops.android.multiverse.core.domain

import kotlinx.coroutines.flow.Flow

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

/** App color mode. */
enum class ThemeMode(val value: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark"),
    ;

    companion object {
        fun fromValue(value: String): ThemeMode = entries.firstOrNull { it.value == value } ?: SYSTEM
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
    ;

    companion object {
        val default: Retention = DAYS_7

        fun fromDays(days: Long): Retention = entries.firstOrNull { it.days == days } ?: default
    }
}

/** User preferences that drive downloads, watchers, storage, and updates. */
data class AppSettings(
    val defaultQuality: Quality = Quality.default,
    val playerMode: PlayerMode = PlayerMode.BUILT_IN,
    val includeCaptionOnShare: Boolean = true,
    val wifiOnlyBackground: Boolean = false,
    val youtubeEngine: YouTubeEngine = YouTubeEngine.DEFAULT,
    val threadsEngine: ThreadsEngine = ThreadsEngine.DEFAULT,
    val cobaltApiUrl: String = DEFAULT_COBALT_API_URL,
    val browserUserAgent: String = DEFAULT_BROWSER_USER_AGENT,
    val instagramFeaturesEnabled: Boolean = false,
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
    val dynamicColor: Boolean = true,
) {
    companion object {
        const val DEFAULT_COBALT_API_URL = "https://api.cobalt.tools"

        const val DEFAULT_BROWSER_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        const val DEFAULT_MAX_CACHE_BYTES = 2L * 1024 * 1024 * 1024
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
