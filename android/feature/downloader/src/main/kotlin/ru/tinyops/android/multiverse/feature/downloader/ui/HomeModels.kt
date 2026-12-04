package ru.tinyops.android.multiverse.feature.downloader.ui

import ru.tinyops.android.multiverse.core.domain.DownloadJob
import ru.tinyops.android.multiverse.core.domain.DownloadStatus
import ru.tinyops.android.multiverse.core.domain.FormatEntry
import ru.tinyops.android.multiverse.core.domain.FormatSummary
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.Quality
import java.util.Locale

/** Format picker content of the Home screen. */
data class FormatSheetState(
    val url: String,
    val platform: Platform,
    val title: String = "",
    val durationSeconds: Double = 0.0,
    val entries: List<FormatEntry> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
)

/** Snapshot rendered by the Home screen. */
data class HomeUiState(
    val url: String = "",
    val platform: Platform = Platform.UNKNOWN,
    /** True when a typed link looks like a URL but belongs to an unsupported service. */
    val unsupported: Boolean = false,
    val clipboardUrl: String? = null,
    val defaultQuality: Quality = Quality.default,
    val activeJobs: List<DownloadJob> = emptyList(),
    val failedJobs: List<DownloadJob> = emptyList(),
    val recentJobs: List<DownloadJob> = emptyList(),
    /** Source links already stored in the library; failed jobs with these links are shown as downloaded. */
    val libraryUrls: Set<String> = emptySet(),
    val sheet: FormatSheetState? = null,
    val message: String? = null,
    /** Action offered next to [message], for example a shortcut to the cookie settings. */
    val messageAction: HomeMessageAction? = null,
    internal val allJobs: List<DownloadJob> = emptyList(),
) {
    val canDownload: Boolean
        get() = url.isNotBlank() && platform != Platform.UNKNOWN

    val canUseClipboard: Boolean
        get() = !clipboardUrl.isNullOrBlank() && clipboardUrl != url
}

/** Callbacks of the Home screen. */
data class HomeCallbacks(
    val onUrlChange: (String) -> Unit = {},
    val onPaste: () -> Unit = {},
    val onUseClipboard: () -> Unit = {},
    val onDownloadDefault: () -> Unit = {},
    val onAudioOnly: () -> Unit = {},
    val onInspectFormats: () -> Unit = {},
    val onDownloadFormat: (Int) -> Unit = {},
    val onCancel: (DownloadJob) -> Unit = {},
    val onRetry: (DownloadJob) -> Unit = {},
    val onDismiss: (DownloadJob) -> Unit = {},
    val onCopyLink: (DownloadJob) -> Unit = {},
    val onClearHistory: () -> Unit = {},
    val onDismissMessage: () -> Unit = {},
    val onDismissSheet: () -> Unit = {},
    val onMessageAction: (HomeMessageAction) -> Unit = {},
)

/** Action attached to a Home message. */
sealed interface HomeMessageAction {
    /** Opens Settings on the cookie row of [platform]. */
    data class OpenCookieSettings(
        val platform: Platform,
    ) : HomeMessageAction
}

/** Quality bucket for a resolution shown in the format picker. */
fun qualityForHeight(height: Int): Quality =
    when {
        height >= 1080 -> Quality.P1080
        height >= 720 -> Quality.P720
        height >= 480 -> Quality.P480
        height >= 360 -> Quality.P360
        else -> Quality.BEST
    }

/** Human readable size, matching the library formatting. */
fun formatSize(bytes: Long): String {
    if (bytes <= 0) return ""
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble() / 1024
    var index = 0
    while (value >= 1024 && index < units.lastIndex) {
        value /= 1024
        index++
    }
    return "${String.format(Locale.US, "%.1f", value).removeSuffix(".0")} ${units[index]}"
}

/** Duration as m:ss or h:mm:ss. */
fun formatDuration(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val rest = total % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, rest)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, rest)
    }
}

/** Formats with a resolution and a known size, highest first. */
val FormatSummary.resolutions: List<FormatEntry>
    get() = entries.filter { it.height > 0 }.sortedByDescending { it.height }

/** Recently completed jobs, newest first, capped to the history size of the Download screen. */
fun recentDownloads(
    jobs: List<DownloadJob>,
    limit: Int = RECENT_DOWNLOADS_LIMIT,
): List<DownloadJob> =
    jobs
        .filter { it.status == DownloadStatus.COMPLETED }
        .sortedByDescending { it.updatedAt }
        .take(limit)

/** Number of completed downloads kept in the Download screen history. */
const val RECENT_DOWNLOADS_LIMIT: Int = 10
