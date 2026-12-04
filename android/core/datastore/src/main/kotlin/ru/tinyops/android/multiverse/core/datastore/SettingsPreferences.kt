package ru.tinyops.android.multiverse.core.datastore

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.PlayerMode
import ru.tinyops.android.multiverse.core.domain.Quality
import ru.tinyops.android.multiverse.core.domain.ThemeMode
import ru.tinyops.android.multiverse.core.domain.ThreadsEngine
import ru.tinyops.android.multiverse.core.domain.YouTubeEngine
import ru.tinyops.android.multiverse.core.domain.YtDlpChannel

internal object SettingsKeys {
    val defaultQuality = stringPreferencesKey("default_quality")
    val playerMode = stringPreferencesKey("player_mode")
    val resumePlaybackMinDurationMs = longPreferencesKey("resume_playback_min_duration_ms")
    val includeCaptionOnShare = booleanPreferencesKey("include_caption_on_share")
    val deleteAfterShare = booleanPreferencesKey("delete_after_share")
    val wifiOnlyBackground = booleanPreferencesKey("wifi_only_background")
    val youtubeEngine = stringPreferencesKey("youtube_engine")
    val threadsEngine = stringPreferencesKey("threads_engine")
    val browserUserAgent = stringPreferencesKey("browser_user_agent")
    val instagramDownloadsEnabled = booleanPreferencesKey("instagram_downloads_enabled")
    val instagramWatchersEnabled = booleanPreferencesKey("instagram_watchers_enabled")
    val legacyInstagramFeaturesEnabled = booleanPreferencesKey("instagram_features_enabled")
    val watchAutoDownload = booleanPreferencesKey("watch_auto_download")
    val watchYoutubeIntervalMinutes = longPreferencesKey("watch_youtube_interval_minutes")
    val watchInstagramStoriesIntervalHours = longPreferencesKey("watch_instagram_stories_interval_hours")
    val watchInstagramPostsIntervalHours = longPreferencesKey("watch_instagram_posts_interval_hours")
    val retentionDays = longPreferencesKey("retention_days")
    val maxCacheBytes = longPreferencesKey("max_cache_bytes")
    val autoUpdateEnabled = booleanPreferencesKey("auto_update_enabled")
    val betaChannelEnabled = booleanPreferencesKey("beta_channel_enabled")
    val ytdlpUpdateChannel = stringPreferencesKey("ytdlp_update_channel")
    val sentryEnabled = booleanPreferencesKey("sentry_enabled")
    val themeMode = stringPreferencesKey("theme_mode")
}

internal fun Preferences.toAppSettings(): AppSettings {
    val defaults = AppSettings()
    return AppSettings(
        defaultQuality = Quality.fromApiValue(this[SettingsKeys.defaultQuality] ?: defaults.defaultQuality.apiValue),
        playerMode = PlayerMode.fromValue(this[SettingsKeys.playerMode] ?: defaults.playerMode.value),
        resumePlaybackMinDurationMs =
            this[SettingsKeys.resumePlaybackMinDurationMs] ?: defaults.resumePlaybackMinDurationMs,
        includeCaptionOnShare = this[SettingsKeys.includeCaptionOnShare] ?: defaults.includeCaptionOnShare,
        deleteAfterShare = this[SettingsKeys.deleteAfterShare] ?: defaults.deleteAfterShare,
        wifiOnlyBackground = this[SettingsKeys.wifiOnlyBackground] ?: defaults.wifiOnlyBackground,
        youtubeEngine = YouTubeEngine.fromValue(this[SettingsKeys.youtubeEngine] ?: defaults.youtubeEngine.value),
        threadsEngine = ThreadsEngine.fromValue(this[SettingsKeys.threadsEngine] ?: defaults.threadsEngine.value),
        browserUserAgent = this[SettingsKeys.browserUserAgent] ?: defaults.browserUserAgent,
        instagramDownloadsEnabled =
            this[SettingsKeys.instagramDownloadsEnabled]
                ?: this[SettingsKeys.legacyInstagramFeaturesEnabled]
                ?: defaults.instagramDownloadsEnabled,
        instagramWatchersEnabled =
            this[SettingsKeys.instagramWatchersEnabled]
                ?: this[SettingsKeys.legacyInstagramFeaturesEnabled]
                ?: defaults.instagramWatchersEnabled,
        watchAutoDownload = this[SettingsKeys.watchAutoDownload] ?: defaults.watchAutoDownload,
        watchYoutubeIntervalMinutes =
            this[SettingsKeys.watchYoutubeIntervalMinutes] ?: defaults.watchYoutubeIntervalMinutes,
        watchInstagramStoriesIntervalHours =
            this[SettingsKeys.watchInstagramStoriesIntervalHours]
                ?: defaults.watchInstagramStoriesIntervalHours,
        watchInstagramPostsIntervalHours =
            this[SettingsKeys.watchInstagramPostsIntervalHours] ?: defaults.watchInstagramPostsIntervalHours,
        retentionDays = this[SettingsKeys.retentionDays] ?: defaults.retentionDays,
        maxCacheBytes = this[SettingsKeys.maxCacheBytes] ?: defaults.maxCacheBytes,
        autoUpdateEnabled = this[SettingsKeys.autoUpdateEnabled] ?: defaults.autoUpdateEnabled,
        betaChannelEnabled = this[SettingsKeys.betaChannelEnabled] ?: defaults.betaChannelEnabled,
        ytdlpUpdateChannel =
            YtDlpChannel.fromValue(this[SettingsKeys.ytdlpUpdateChannel] ?: defaults.ytdlpUpdateChannel.value),
        sentryEnabled = this[SettingsKeys.sentryEnabled] ?: defaults.sentryEnabled,
        themeMode = ThemeMode.fromValue(this[SettingsKeys.themeMode] ?: defaults.themeMode.value),
    )
}

internal fun MutablePreferences.writeAppSettings(settings: AppSettings) {
    this[SettingsKeys.defaultQuality] = settings.defaultQuality.apiValue
    this[SettingsKeys.playerMode] = settings.playerMode.value
    this[SettingsKeys.resumePlaybackMinDurationMs] = settings.resumePlaybackMinDurationMs
    this[SettingsKeys.includeCaptionOnShare] = settings.includeCaptionOnShare
    this[SettingsKeys.deleteAfterShare] = settings.deleteAfterShare
    this[SettingsKeys.wifiOnlyBackground] = settings.wifiOnlyBackground
    this[SettingsKeys.youtubeEngine] = settings.youtubeEngine.value
    this[SettingsKeys.threadsEngine] = settings.threadsEngine.value
    this[SettingsKeys.browserUserAgent] = settings.browserUserAgent
    this[SettingsKeys.instagramDownloadsEnabled] = settings.instagramDownloadsEnabled
    this[SettingsKeys.instagramWatchersEnabled] = settings.instagramWatchersEnabled
    remove(SettingsKeys.legacyInstagramFeaturesEnabled)
    this[SettingsKeys.watchAutoDownload] = settings.watchAutoDownload
    this[SettingsKeys.watchYoutubeIntervalMinutes] = settings.watchYoutubeIntervalMinutes
    this[SettingsKeys.watchInstagramStoriesIntervalHours] = settings.watchInstagramStoriesIntervalHours
    this[SettingsKeys.watchInstagramPostsIntervalHours] = settings.watchInstagramPostsIntervalHours
    this[SettingsKeys.retentionDays] = settings.retentionDays
    this[SettingsKeys.maxCacheBytes] = settings.maxCacheBytes
    this[SettingsKeys.autoUpdateEnabled] = settings.autoUpdateEnabled
    this[SettingsKeys.betaChannelEnabled] = settings.betaChannelEnabled
    this[SettingsKeys.ytdlpUpdateChannel] = settings.ytdlpUpdateChannel.value
    this[SettingsKeys.sentryEnabled] = settings.sentryEnabled
    this[SettingsKeys.themeMode] = settings.themeMode.value
}
