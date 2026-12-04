package ru.tinyops.android.multiverse.feature.downloader.worker

import android.app.PendingIntent
import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import ru.tinyops.android.multiverse.core.domain.DownloadJobStore
import ru.tinyops.android.multiverse.core.domain.DownloadMode
import ru.tinyops.android.multiverse.core.domain.DownloadStatus
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.Quality
import ru.tinyops.android.multiverse.core.usecase.download.DownloadRequest
import ru.tinyops.android.multiverse.core.usecase.download.DownloadService
import ru.tinyops.android.multiverse.core.usecase.download.DownloadStage
import ru.tinyops.android.multiverse.feature.downloader.downloadErrorText

/**
 * Runs one download as a foreground worker.
 *
 * Progress is mirrored into the job row and the notification. Cancelling the work (from the
 * notification action or the queue card) stops the running yt-dlp process as well.
 */
@HiltWorker
class DownloadWorker
    @AssistedInject
    constructor(
        @Assisted appContext: Context,
        @Assisted params: WorkerParameters,
        private val service: DownloadService,
        private val jobs: DownloadJobStore,
        private val notifications: DownloadNotifications,
        private val errorReporter: ErrorReporter,
    ) : CoroutineWorker(appContext, params) {
        private val jobId: String? = inputData.getString(DownloadWork.KEY_JOB_ID)

        override suspend fun doWork(): Result {
            val jobId = jobId ?: return Result.failure()
            val url = inputData.getString(DownloadWork.KEY_URL) ?: return Result.failure()
            val request =
                DownloadRequest(
                    jobId = jobId,
                    url = url,
                    mode = mode(),
                    quality = inputData.getString(DownloadWork.KEY_QUALITY)?.let(Quality::fromApiValue),
                    mute = inputData.getBoolean(DownloadWork.KEY_MUTE, false),
                )
            val label = inputData.getString(DownloadWork.KEY_LABEL).orEmpty()
            val cancelIntent = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
            try {
                setForeground(
                    notifications.foreground(jobId, label, DownloadStage.EXTRACTING, 0, cancelIntent),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorReporter.reportWarning(TAG, "failed to promote download worker $jobId to foreground", error)
            }

            val publisher = ProgressPublisher(jobId, label, cancelIntent, notifications)
            return coroutineScope {
                val watcher = launch { stopProcessOnCancel(jobId) }
                try {
                    val outcome = service.download(request) { stage, percent -> publisher.publish(stage, percent) }
                    notifications.completed(jobId, outcome.title, outcome.items.size)
                    Result.success()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    notifications.failed(jobId, downloadErrorText(applicationContext, error))
                    Result.failure()
                } finally {
                    watcher.cancel()
                    withContext(NonCancellable) {
                        publisher.close()
                        notifications.dismiss(jobId)
                    }
                }
            }
        }

        /** Runs while the worker is cancelled; stops the extractor process before the coroutine ends. */
        private suspend fun stopProcessOnCancel(jobId: String) {
            try {
                awaitCancellation()
            } finally {
                withContext(NonCancellable) {
                    service.cancel(jobId)
                    notifications.dismiss(jobId)
                }
            }
        }

        private fun mode(): DownloadMode =
            inputData.getString(DownloadWork.KEY_MODE)
                ?.let { value -> DownloadMode.entries.firstOrNull { it.name == value } }
                ?: DownloadMode.VIDEO

        /** Throttled progress writes; yt-dlp emits progress from its reader thread. */
        private inner class ProgressPublisher(
            private val jobId: String,
            private val label: String,
            private val cancelIntent: PendingIntent?,
            private val notifications: DownloadNotifications,
        ) {
            private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
            private val lock = Any()
            private var lastStage: DownloadStage? = null
            private var lastPercent = -1
            private var closed = false

            fun publish(
                stage: DownloadStage,
                percent: Int,
            ) {
                synchronized(lock) {
                    if (closed) return
                    if (stage == lastStage && percent - lastPercent < PROGRESS_STEP) return
                    lastStage = stage
                    lastPercent = percent
                }
                // The row is updated before the service stores the final status, so a late
                // progress event cannot flip a finished job back to running.
                runBlocking {
                    try {
                        jobs.updateProgress(jobId, percent, DownloadStatus.RUNNING)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        errorReporter.reportWarning(TAG, "failed to update progress for $jobId", error)
                    }
                }
                scope.launch {
                    val active = synchronized(lock) { !closed }
                    if (active) {
                        notifications.progress(jobId, label, stage, percent, cancelIntent)
                    }
                }
            }

            suspend fun close() {
                synchronized(lock) { closed = true }
                scope.coroutineContext[Job]?.cancelAndJoin()
            }
        }

        private companion object {
            const val TAG = "DownloadWorker"
            const val PROGRESS_STEP = 2
        }
    }
