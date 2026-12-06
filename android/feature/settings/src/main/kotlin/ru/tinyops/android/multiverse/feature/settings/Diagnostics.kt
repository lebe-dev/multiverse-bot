package ru.tinyops.android.multiverse.feature.settings

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Device facts included in the debug log. */
data class DeviceDescription(
    val manufacturer: String,
    val model: String,
    val androidRelease: String,
    val sdk: Int,
)

/**
 * Builds the redacted debug log.
 *
 * Cookie contents, tokens, and request headers are never included; only presence and
 * timestamps of stored cookies are reported.
 */
fun buildDiagnosticsLog(
    state: SettingsUiState,
    appVersion: String,
    gitHash: String,
    device: DeviceDescription,
    now: Instant,
): String {
    val settings = state.settings
    val cookies =
        state.visibleCookies.joinToString(separator = ", ") { status ->
            val stored = status.updatedAt?.let { "updated ${LOG_TIME.format(it)}" } ?: "not imported"
            "${status.platform.key}=$stored"
        }
    return buildString {
        appendLine("Multiverse diagnostics")
        appendLine("Generated: ${LOG_TIME.format(now)}")
        appendLine("App: $appVersion ($gitHash)")
        appendLine("Android: ${device.androidRelease} (SDK ${device.sdk})")
        appendLine("Device: ${device.manufacturer} ${device.model}")
        appendLine("Appearance: theme=${settings.themeMode.value}")
        appendLine(
            "Downloads: quality=${settings.defaultQuality.apiValue}, " +
                "player=${settings.playerMode.value}, " +
                "caption=${onOff(settings.includeCaptionOnShare)}, " +
                "wifi only=${onOff(settings.wifiOnlyBackground)}",
        )
        appendLine("Engines: youtube=${settings.youtubeEngine.value}, threads=${settings.threadsEngine.value}")
        appendLine("Browser User-Agent: ${settings.browserUserAgent}")
        appendLine(
            "Instagram: downloads=${onOff(settings.instagramDownloadsEnabled)}, " +
                "watchers=${onOff(settings.instagramWatchersEnabled)}",
        )
        appendLine(
            "Watchers: auto download=${onOff(settings.watchAutoDownload)}, " +
                "youtube=${settings.watchYoutubeIntervalMinutes}m, " +
                "stories=${settings.watchInstagramStoriesIntervalHours}h, " +
                "posts=${settings.watchInstagramPostsIntervalHours}h",
        )
        appendLine(
            "Storage: retention=${settings.retentionDays}d, " +
                "used=${state.usedBytes} B, quota=${settings.maxCacheBytes} B",
        )
        appendLine("Cookies: $cookies")
        appendLine("Updates: auto=${onOff(settings.autoUpdateEnabled)}, beta=${onOff(settings.betaChannelEnabled)}")
        appendLine("yt-dlp: ${state.ytdlpVersion ?: "unknown"}")
        appendLine("Sentry: ${onOff(settings.sentryEnabled)}")
        if (state.recentLogs.isNotEmpty()) {
            appendLine()
            appendLine("Recent errors:")
            state.recentLogs.forEach { entry ->
                val typeSuffix = entry.errorType?.let { " ($it)" }.orEmpty()
                val time = LOG_TIME.format(entry.timestamp)
                appendLine("$time [${entry.level}/${entry.tag}]$typeSuffix: ${entry.message}")
            }
        }
    }
}

private fun onOff(value: Boolean): String = if (value) "on" else "off"

private val LOG_TIME: DateTimeFormatter =
    DateTimeFormatter.ISO_LOCAL_DATE_TIME.withZone(ZoneOffset.UTC)
