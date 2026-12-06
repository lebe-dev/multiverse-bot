@file:Suppress("TooGenericExceptionCaught", "ThrowsCount")

package ru.tinyops.android.multiverse.core.usecase.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.DownloadJob
import ru.tinyops.android.multiverse.core.domain.DownloadJobStore
import ru.tinyops.android.multiverse.core.domain.DownloadMode
import ru.tinyops.android.multiverse.core.domain.DownloadStatus
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.FormatSummary
import ru.tinyops.android.multiverse.core.domain.MediaItem
import ru.tinyops.android.multiverse.core.domain.MediaLibraryStore
import ru.tinyops.android.multiverse.core.domain.MediaProber
import ru.tinyops.android.multiverse.core.domain.MediaProcessor
import ru.tinyops.android.multiverse.core.domain.MediaResult
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.Quality
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.domain.YouTubeEngine
import ru.tinyops.android.multiverse.core.usecase.retention.RetentionService
import java.io.File
import java.time.Clock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Runs a download end to end: platform detection, backend fan-out, probing, atomic commit into
 * the temporary library, retention expiry, quota enforcement, and job bookkeeping.
 *
 * Failures keep their class so callers can tell expected content states from real errors.
 */
class DownloadService(
    private val settings: SettingsRepository,
    private val engines: DownloadEngineProvider,
    private val storage: DownloadStorage,
    private val library: MediaLibraryStore,
    private val jobs: DownloadJobStore,
    private val prober: MediaProber,
    private val processor: MediaProcessor,
    private val previews: MediaPreviewWriter,
    private val retention: RetentionService,
    private val reporter: DownloadErrorReporter,
    private val errorReporter: ErrorReporter = ErrorReporter.NOOP,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val active = ConcurrentHashMap<String, DownloadBackends>()

    /** Platform of [url] under the current settings, or [Platform.UNKNOWN]. */
    suspend fun detectPlatform(url: String): Platform = engines.detector(settings.current()).detect(url)

    /** Resolutions and sizes of [url]; requires a backend with format analysis. */
    suspend fun analyzeFormats(url: String): FormatSummary {
        val current = settings.current()
        val platform = engines.detector(current).detect(url)
        if (platform == Platform.UNKNOWN) {
            throw DownloadError.UnsupportedPlatform("unsupported url: $url")
        }

        val scratchName = "analyze-${UUID.randomUUID()}"
        val scratch = storage.scratchDirectory(scratchName)
        try {
            val backends = engines.backends(current, scratch, scratchName) {}
            val quality =
                backends.qualityDownloader?.takeIf { it.supports(platform) }
                    ?: throw DownloadError.UnsupportedPlatform("format analysis is unavailable for ${platform.key}")
            return quality.analyzeFormats(url)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            report(error)
            throw error
        } finally {
            storage.clearScratch(scratchName)
        }
    }

    /**
     * Downloads [request] and stores every item in the library.
     *
     * Progress is reported as [DownloadStage] and a percentage in `0..100`. The call throws the
     * failure after the job row was updated, so callers only have to surface the message.
     */
    suspend fun download(
        request: DownloadRequest,
        onProgress: (DownloadStage, Int) -> Unit = { _, _ -> },
    ): DownloadOutcome {
        val current = settings.current()
        val platform = engines.detector(current).detect(request.url)
        val quality = request.quality ?: current.defaultQuality
        val createdAt = clock.instant()
        val job =
            DownloadJob(
                id = request.jobId,
                sourceUrl = request.url,
                platform = platform,
                mode = request.mode,
                quality = quality,
                status = DownloadStatus.RUNNING,
                createdAt = createdAt,
                updatedAt = createdAt,
            )
        jobs.save(job)

        if (platform == Platform.UNKNOWN) {
            val error = DownloadError.UnsupportedPlatform("unsupported url: ${request.url}")
            fail(job, error)
            throw error
        }

        val scratch = storage.scratchDirectory(request.jobId)
        try {
            onProgress(DownloadStage.EXTRACTING, 0)
            val backends =
                engines.backends(current, scratch, request.jobId) { percent ->
                    onProgress(DownloadStage.DOWNLOADING, percent)
                }
            active[request.jobId] = backends

            val result = downloadWith(backends, current, platform, request, quality)
            if (result.items.isEmpty()) {
                throw DownloadError.NoMedia()
            }
            val prepared = if (request.mute) muteVideos(result, scratch) else result

            onProgress(DownloadStage.MUXING, 95)
            val saved = persist(request.jobId, platform, request.url, prepared)
            onProgress(DownloadStage.MUXING, 100)
            val completed =
                job.copy(
                    status = DownloadStatus.COMPLETED,
                    progress = 100,
                    title = result.title,
                    updatedAt = clock.instant(),
                )
            jobs.save(completed)
            runCatchingQuota()
            return DownloadOutcome(jobId = request.jobId, title = result.title, items = saved)
        } catch (cancelled: CancellationException) {
            active[request.jobId]?.cancel?.invoke()
            withContext(NonCancellable) {
                jobs.save(job.copy(status = DownloadStatus.CANCELLED, updatedAt = clock.instant()))
                storage.clearScratch(request.jobId)
            }
            throw cancelled
        } catch (error: Throwable) {
            withContext(NonCancellable) {
                fail(job, error)
                storage.clearScratch(request.jobId)
            }
            throw error
        } finally {
            active.remove(request.jobId)
        }
    }

    /** Stops the backend processes of a running job. Returns false when the job is not active. */
    fun cancel(jobId: String): Boolean = active[jobId]?.cancel?.invoke() ?: false

    private suspend fun downloadWith(
        backends: DownloadBackends,
        settings: AppSettings,
        platform: Platform,
        request: DownloadRequest,
        quality: Quality,
    ): MediaResult {
        if (request.mode == DownloadMode.AUDIO) {
            val audio =
                backends.qualityDownloader?.takeIf { it.supports(platform) }
                    ?: throw DownloadError.UnsupportedPlatform("audio downloads are unavailable for ${platform.key}")
            return audio.downloadAudio(request.url)
        }

        val qualityDownloader = backends.qualityDownloader
        if (qualityDownloader != null && qualityDownloader.supports(platform) && prefersQuality(settings, platform)) {
            try {
                return if (quality == Quality.BEST) {
                    qualityDownloader.downloadBest(request.url)
                } else {
                    qualityDownloader.downloadQuality(request.url, quality)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: DownloadError) {
                if (error.isExpected) throw error
                // Fall through to the fan-out, which retries yt-dlp and the other backends.
            } catch (ignored: Exception) {
                // Fall through to the fan-out, which retries yt-dlp and the other backends.
            }
        }
        return backends.downloader.download(request.url)
    }

    private fun prefersQuality(
        settings: AppSettings,
        platform: Platform,
    ): Boolean =
        when (platform) {
            // Instagram is served by the native scraper, which returns every carousel slide.
            Platform.INSTAGRAM -> false
            Platform.YOUTUBE -> settings.youtubeEngine == YouTubeEngine.DEFAULT
            else -> true
        }

    /** Rewrites every downloaded video without its audio track, keeping the original file path. */
    private suspend fun muteVideos(
        result: MediaResult,
        scratch: File,
    ): MediaResult {
        val items =
            result.items.mapIndexed { index, item ->
                if (item.type != MediaType.VIDEO) {
                    item
                } else {
                    val source = File(item.filePath)
                    val silent = File(scratch, "muted-$index-${source.name}")
                    val output = File(processor.removeAudio(source.absolutePath, silent.absolutePath))
                    if (output.absolutePath != source.absolutePath) {
                        output.copyTo(source, overwrite = true)
                        output.delete()
                    }
                    item.copy(size = source.length())
                }
            }
        return result.copy(items = items)
    }

    private suspend fun persist(
        jobId: String,
        platform: Platform,
        sourceUrl: String,
        result: MediaResult,
    ): List<DownloadedMedia> {
        val createdAt = clock.instant()
        val expiresAt = retention.expiryFor(createdAt)
        val drafts = mutableListOf<PendingMedia>()
        val staged = mutableListOf<StagedItem>()

        result.items.forEachIndexed { index, item ->
            val mediaFile = File(item.filePath)
            if (!mediaFile.exists()) {
                throw DownloadError.DownloadFailed("downloaded file is missing: ${mediaFile.name}")
            }
            val metadata = prober.probe(item.filePath)
            val previewDirectory = File(storage.scratchDirectory(jobId), "preview-$index")
            val thumb =
                if (item.type == MediaType.AUDIO) {
                    null
                } else {
                    previews.writeThumbnail(item.filePath, previewDirectory)
                }
            val draft =
                PendingMedia(
                    itemId = UUID.randomUUID().toString(),
                    source = item,
                    title = result.title.ifBlank { mediaFile.nameWithoutExtension },
                    description = result.description.trim(),
                    width = if (metadata.width > 0) metadata.width else item.width,
                    height = if (metadata.height > 0) metadata.height else item.height,
                    durationMs = if (metadata.durationMs > 0) metadata.durationMs else item.durationMs,
                    mimeType = item.mimeType ?: metadata.mimeType,
                    size = if (item.size > 0) item.size else mediaFile.length(),
                )
            drafts += draft
            staged +=
                StagedItem(
                    itemId = draft.itemId,
                    mediaFile = mediaFile,
                    thumbFile = thumb,
                    extraFiles = item.subtitlePaths.map(::File).filter { it.exists() },
                )
        }

        val committed = storage.commitItems(jobId, staged)
        return committed.zip(drafts).map { (files, draft) ->
            DownloadedMedia(
                id = draft.itemId,
                groupId = jobId,
                sourceUrl = sourceUrl,
                platform = platform,
                title = draft.title,
                description = draft.description,
                mediaType = draft.source.type,
                filePath = files.mediaFile.absolutePath,
                thumbPath = files.thumbFile?.absolutePath,
                mimeType = draft.mimeType,
                sizeBytes = files.mediaFile.length().takeIf { it > 0 } ?: draft.size,
                width = draft.width,
                height = draft.height,
                durationMs = draft.durationMs,
                createdAt = createdAt,
                expiresAt = expiresAt,
            ).also { library.save(it) }
        }
    }

    private suspend fun fail(
        job: DownloadJob,
        error: Throwable,
    ) {
        jobs.save(
            job.copy(
                status = DownloadStatus.FAILED,
                errorKind = downloadErrorKind(error),
                errorMessage = error.message ?: error.javaClass.simpleName,
                updatedAt = clock.instant(),
            ),
        )
        report(error)
    }

    private suspend fun runCatchingQuota() {
        try {
            retention.enforceQuota()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            report(error)
        }
    }

    private fun report(error: Throwable) {
        if (isReportable(error)) {
            reporter.capture(error)
        } else {
            errorReporter.reportWarning("DownloadService", error.message ?: error.javaClass.simpleName, error)
        }
    }

    private data class PendingMedia(
        val itemId: String,
        val source: MediaItem,
        val title: String,
        val description: String,
        val width: Int,
        val height: Int,
        val durationMs: Long,
        val mimeType: String?,
        val size: Long,
    )
}

/** Stable job error kind for a failure: the class name of the [DownloadError] family. */
fun downloadErrorKind(error: Throwable): String =
    when (error) {
        is DownloadError.ContentUnavailable -> "ContentUnavailable"
        is DownloadError.NoMedia -> "NoMedia"
        is DownloadError.UnsupportedPlatform -> "UnsupportedPlatform"
        is DownloadError.NotImplemented -> "NotImplemented"
        is DownloadError.RateLimited -> "RateLimited"
        else -> "DownloadFailed"
    }

/**
 * True for failures worth reporting: unexpected exceptions and [DownloadError.DownloadFailed].
 * Content states, rate limits, and unsupported links are normal user outcomes and stay local.
 */
fun isReportable(error: Throwable): Boolean = error !is DownloadError || error is DownloadError.DownloadFailed
