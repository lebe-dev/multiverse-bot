package ru.tinyops.android.multiverse.core.domain

/**
 * Failure taxonomy for downloads.
 *
 * [ContentUnavailable] and [NoMedia] describe expected conditions and are shown to the
 * user without error reporting. [DownloadFailed] and [UnsupportedPlatform] are unexpected
 * and eligible for reporting.
 */
sealed class DownloadError(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    /** Source refused to show the content: deleted, private, or login-only. */
    class ContentUnavailable(
        message: String = "content unavailable",
        cause: Throwable? = null,
    ) : DownloadError(message, cause)

    /** Content exists but has nothing to download, for example a text-only post. */
    class NoMedia(
        message: String = "no downloadable media",
        cause: Throwable? = null,
    ) : DownloadError(message, cause)

    /** URL does not match any registered or enabled platform. */
    class UnsupportedPlatform(
        message: String = "unsupported platform",
        cause: Throwable? = null,
    ) : DownloadError(message, cause)

    /** Unexpected extractor, network, or muxing failure. */
    class DownloadFailed(
        message: String = "download failed",
        cause: Throwable? = null,
    ) : DownloadError(message, cause)

    /** Capability is not provided by the current build. */
    class NotImplemented(
        message: String = "not implemented",
        cause: Throwable? = null,
    ) : DownloadError(message, cause)

    /** True for errors that describe an expected state and must not be reported. */
    val isExpected: Boolean
        get() = this is ContentUnavailable || this is NoMedia
}
