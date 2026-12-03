package ru.tinyops.android.multiverse.feature.updater

import java.time.Instant

/** Failures raised by the self-updater. */
sealed class UpdateError(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    /** The release feed could not be reached. */
    class Network(
        message: String,
        cause: Throwable? = null,
    ) : UpdateError(message, cause)

    /** The GitHub API refused the request because the rate limit is exhausted. */
    class RateLimited(
        val resetAt: Instant?,
    ) : UpdateError("GitHub API rate limit reached")

    /** The GitHub API answered with an unexpected status code. */
    class Server(
        val statusCode: Int,
    ) : UpdateError("GitHub API responded with HTTP $statusCode")

    /** The release feed or an asset listing could not be parsed. */
    class InvalidResponse(
        message: String,
        cause: Throwable? = null,
    ) : UpdateError(message, cause)

    /** The downloaded file does not match the published checksum. */
    class ChecksumMismatch(
        val assetName: String,
    ) : UpdateError("SHA-256 mismatch for $assetName")

    /** The checksum file has no entry for the downloaded APK. */
    class MissingChecksum(
        val assetName: String,
    ) : UpdateError("no SHA-256 entry for $assetName")

    /** An asset could not be downloaded. */
    class DownloadFailed(
        message: String,
        cause: Throwable? = null,
    ) : UpdateError(message, cause)
}
