package ru.tinyops.android.multiverse.feature.downloader.pipeline

import ru.tinyops.android.multiverse.core.domain.FormatSummary
import ru.tinyops.android.multiverse.core.domain.MediaResult
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.Quality
import ru.tinyops.android.multiverse.core.usecase.download.QualityCapableDownloader
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpDownloader
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpFormat

/**
 * yt-dlp bound to one job: the job id is the process id, so the notification cancel action
 * can stop the running process, and progress reaches the worker.
 */
class JobYtDlpDownloader(
    private val delegate: YtDlpDownloader,
    private val processId: String,
    private val defaultQuality: Quality,
    private val onProgress: (Int) -> Unit,
) : QualityCapableDownloader {
    override fun supports(platform: Platform): Boolean = delegate.supports(platform)

    override suspend fun download(url: String): MediaResult = downloadQuality(url, defaultQuality)

    override suspend fun downloadQuality(
        url: String,
        quality: Quality,
    ): MediaResult = downloadMedia(url, YtDlpFormat.Video(quality))

    override suspend fun downloadBest(url: String): MediaResult = downloadMedia(url, YtDlpFormat.Best)

    override suspend fun downloadAudio(url: String): MediaResult = downloadMedia(url, YtDlpFormat.Audio)

    override suspend fun analyzeFormats(url: String): FormatSummary = delegate.analyzeFormats(url)

    fun cancel(): Boolean = delegate.cancel(processId)

    private suspend fun downloadMedia(
        url: String,
        format: YtDlpFormat,
    ): MediaResult =
        delegate.downloadMedia(url, format, processId) { progress, _, _ ->
            onProgress(progress.toInt().coerceIn(0, 99))
        }
}
