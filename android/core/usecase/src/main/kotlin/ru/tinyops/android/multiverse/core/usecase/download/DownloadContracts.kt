package ru.tinyops.android.multiverse.core.usecase.download

import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.DownloadMode
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.Downloader
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.PlatformDetector
import ru.tinyops.android.multiverse.core.domain.Quality
import ru.tinyops.android.multiverse.core.domain.QualityDownloader
import java.io.File
import java.util.UUID

/** Phase of a running download, shown in the queue card and the foreground notification. */
enum class DownloadStage {
    EXTRACTING,
    DOWNLOADING,
    MUXING,
}

/** A download request. A null [quality] means the default quality from settings. */
data class DownloadRequest(
    val url: String,
    val mode: DownloadMode = DownloadMode.VIDEO,
    val quality: Quality? = null,
    /** Stores videos without their audio track. */
    val mute: Boolean = false,
    val jobId: String = UUID.randomUUID().toString(),
)

/** Completed download: the library rows that were stored for the job. */
data class DownloadOutcome(
    val jobId: String,
    val title: String,
    val items: List<DownloadedMedia>,
)

/** A file staged in the job scratch directory, ready to be moved into the library. */
data class StagedItem(
    val itemId: String,
    val mediaFile: File,
    val thumbFile: File? = null,
    /** Sidecar files that belong to the item, such as subtitles. */
    val extraFiles: List<File> = emptyList(),
)

/** Staged item after it was moved into the library directory. */
data class CommittedItem(
    val itemId: String,
    val mediaFile: File,
    val thumbFile: File? = null,
)

/** Job scratch and library file operations needed by the download service. */
interface DownloadStorage {
    fun scratchDirectory(jobId: String): File

    fun clearScratch(jobId: String)

    /** Moves every staged item into its library directory and clears the job scratch. */
    fun commitItems(
        jobId: String,
        items: List<StagedItem>,
    ): List<CommittedItem>
}

/** Writes a preview frame next to a downloaded video so the library has a thumbnail. */
fun interface MediaPreviewWriter {
    suspend fun writeThumbnail(
        videoPath: String,
        directory: File,
    ): File?
}

/** Receives unexpected download failures. Expected content states never reach this port. */
fun interface DownloadErrorReporter {
    fun capture(error: Throwable)
}

/** Downloader that also handles explicit quality, audio extraction, and format analysis. */
interface QualityCapableDownloader : Downloader, QualityDownloader

/** Backends assembled for one job: the fan-out, the quality path, and process cancellation. */
data class DownloadBackends(
    val downloader: Downloader,
    val qualityDownloader: QualityCapableDownloader? = null,
    val cancel: () -> Boolean = { false },
)

/**
 * Builds the platform detector and the backend fan-out for the current settings.
 *
 * The detector honors the platform toggles and the fan-out follows the backend order of the
 * bot, so the service stays free of downloader-specific wiring.
 */
interface DownloadEngineProvider {
    fun detector(settings: AppSettings): PlatformDetector

    fun backends(
        settings: AppSettings,
        scratchDirectory: File,
        processId: String,
        onProgress: (Int) -> Unit,
    ): DownloadBackends
}

/** Platform availability for the current settings. */
fun platformGate(settings: AppSettings): (Platform) -> Boolean =
    { platform ->
        platform != Platform.INSTAGRAM || settings.instagramDownloadsEnabled
    }
