package ru.tinyops.android.multiverse.feature.updater

import ru.tinyops.android.multiverse.core.domain.SemVer
import java.io.File
import java.time.Instant

/** A file attached to a GitHub release. */
data class ReleaseAsset(
    val name: String,
    val url: String,
    val sizeBytes: Long,
)

/** A release that ships an APK for this device. */
data class AvailableUpdate(
    val version: SemVer,
    val title: String,
    val releaseNotes: String,
    val prerelease: Boolean,
    val apk: ReleaseAsset,
    val checksums: ReleaseAsset,
    val publishedAt: Instant?,
) {
    /** True when the release belongs to the beta channel. */
    val isBeta: Boolean
        get() = prerelease || !version.isStable
}

/** Device facts the updater needs to pick a release asset. */
data class UpdateDeviceInfo(
    val installedVersion: String,
    val supportedAbis: List<String>,
)

/** Outcome of a update check. */
sealed interface UpdateCheckResult {
    data class Available(
        val update: AvailableUpdate,
        val checkedAt: Instant,
    ) : UpdateCheckResult

    data class UpToDate(
        val checkedAt: Instant,
    ) : UpdateCheckResult

    data class Failed(
        val error: UpdateError,
        val checkedAt: Instant,
    ) : UpdateCheckResult
}

/** Download pipeline states emitted while fetching an APK. */
sealed interface DownloadStatus {
    data class Progress(
        val downloadedBytes: Long,
        val totalBytes: Long?,
    ) : DownloadStatus

    data object Verifying : DownloadStatus

    data class Verified(
        val apk: File,
    ) : DownloadStatus

    data class Failed(
        val message: String,
        val cause: Throwable? = null,
    ) : DownloadStatus
}
