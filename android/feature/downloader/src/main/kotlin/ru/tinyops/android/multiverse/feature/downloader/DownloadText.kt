package ru.tinyops.android.multiverse.feature.downloader

import android.content.Context
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.usecase.download.downloadErrorKind

/** Display name of a platform for pills and cards. */
fun platformLabel(platform: Platform): String =
    when (platform) {
        Platform.YOUTUBE -> "YouTube"
        Platform.INSTAGRAM -> "Instagram"
        Platform.TWITTER -> "X"
        Platform.THREADS -> "Threads"
        Platform.GIPHY -> "GIPHY"
        Platform.REDDIT -> "Reddit"
        Platform.UNKNOWN -> "Link"
    }

/** User-facing text for a stored download failure. */
fun downloadErrorText(
    context: Context,
    errorKind: String?,
): String =
    when (errorKind) {
        "ContentUnavailable" -> context.getString(R.string.download_error_unavailable)
        "NoMedia" -> context.getString(R.string.download_error_no_media)
        "UnsupportedPlatform" -> context.getString(R.string.download_error_unsupported)
        "RateLimited" -> context.getString(R.string.download_error_rate_limited)
        else -> context.getString(R.string.download_error_failed)
    }

/** Error text of a live exception, for notifications raised before the job row is read back. */
fun downloadErrorText(
    context: Context,
    error: Throwable,
): String = downloadErrorText(context, downloadErrorKind(error))
