package ru.tinyops.android.multiverse.feature.downloader.worker

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import ru.tinyops.android.multiverse.core.domain.DownloadJob
import ru.tinyops.android.multiverse.core.domain.DownloadJobStore
import ru.tinyops.android.multiverse.core.domain.DownloadMode
import ru.tinyops.android.multiverse.core.domain.DownloadStatus
import ru.tinyops.android.multiverse.core.domain.Quality
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.usecase.download.DownloadRequest
import ru.tinyops.android.multiverse.feature.downloader.detector.SharedLinkDetector
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** Input keys and unique work names of a download job. */
object DownloadWork {
    const val KEY_JOB_ID = "job_id"
    const val KEY_URL = "url"
    const val KEY_MODE = "mode"
    const val KEY_QUALITY = "quality"
    const val KEY_MUTE = "mute"
    const val KEY_LABEL = "label"

    fun uniqueName(jobId: String): String = "download-$jobId"
}

/**
 * Queues a download in the background.
 *
 * The job row is written before the work is enqueued so the Home screen shows a queued card
 * immediately, even before the worker starts.
 */
@Singleton
class DownloadEnqueuer
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val jobs: DownloadJobStore,
        private val settings: SettingsRepository,
        private val detector: SharedLinkDetector,
    ) {
        suspend fun enqueue(
            request: DownloadRequest,
            label: String = request.url,
        ): String {
            val current = settings.current()
            val platform = detector.detect(request.url)
            val quality = request.quality ?: current.defaultQuality
            val now = Instant.now()
            jobs.save(
                DownloadJob(
                    id = request.jobId,
                    sourceUrl = request.url,
                    platform = platform,
                    mode = request.mode,
                    quality = quality,
                    status = DownloadStatus.QUEUED,
                    createdAt = now,
                    updatedAt = now,
                ),
            )

            val work =
                OneTimeWorkRequestBuilder<DownloadWorker>()
                    .setInputData(inputData(request, quality, label))
                    .addTag(TAG)
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                DownloadWork.uniqueName(request.jobId),
                ExistingWorkPolicy.KEEP,
                work,
            )
            return request.jobId
        }

        /** Queues a new job for [url]; [quality] null uses the default quality from settings. */
        suspend fun enqueueNew(
            url: String,
            mode: DownloadMode = DownloadMode.VIDEO,
            quality: Quality? = null,
        ): String = enqueue(DownloadRequest(url = url, mode = mode, quality = quality))

        fun cancel(jobId: String) {
            WorkManager.getInstance(context).cancelUniqueWork(DownloadWork.uniqueName(jobId))
        }

        private fun inputData(
            request: DownloadRequest,
            quality: Quality,
            label: String,
        ): Data =
            workDataOf(
                DownloadWork.KEY_JOB_ID to request.jobId,
                DownloadWork.KEY_URL to request.url,
                DownloadWork.KEY_MODE to request.mode.name,
                DownloadWork.KEY_QUALITY to quality.apiValue,
                DownloadWork.KEY_MUTE to request.mute,
                DownloadWork.KEY_LABEL to label,
            )

        private companion object {
            const val TAG = "download"
        }
    }
