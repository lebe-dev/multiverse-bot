package ru.tinyops.android.multiverse.feature.downloader.ytdlp

import ru.tinyops.android.multiverse.core.domain.DownloadError

/** Maps yt-dlp diagnostics onto the shared download error taxonomy. */
internal object YtDlpErrorClassifier {
    private val noMediaMarkers =
        listOf(
            "there is no video",
            "no video in this post",
            "does not contain a video",
            "no downloadable media",
            "no media found",
            "no formats found",
        )

    private val rateLimitedMarkers =
        listOf(
            "http error 429",
            "too many requests",
            "rate limit",
        )

    private val contentUnavailableMarkers =
        listOf(
            "private video",
            "video is private",
            "account is private",
            "video unavailable",
            "video is unavailable",
            "video is not available",
            "content is not available",
            "has been removed",
            "has been deleted",
            "removed by the uploader",
            "no longer available",
            "post is unavailable",
            "login required",
            "sign in to confirm",
            "confirm you're not a bot",
            "members-only",
            "http error 401",
            "http error 403",
            "http error 404",
            "http error 410",
        )

    fun classify(message: String): DownloadError {
        val text = message.lowercase()
        val summary = message.lineSequence().map(String::trim).firstOrNull { it.isNotEmpty() } ?: DEFAULT_MESSAGE

        return when {
            noMediaMarkers.any(text::contains) -> DownloadError.NoMedia(summary)
            rateLimitedMarkers.any(text::contains) -> DownloadError.RateLimited(summary)
            contentUnavailableMarkers.any(text::contains) -> DownloadError.ContentUnavailable(summary)
            else -> DownloadError.DownloadFailed(summary)
        }
    }

    private const val DEFAULT_MESSAGE = "yt-dlp failed"
}
