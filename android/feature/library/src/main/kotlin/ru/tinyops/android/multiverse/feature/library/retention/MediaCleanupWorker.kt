package ru.tinyops.android.multiverse.feature.library.retention

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.usecase.retention.RetentionService

/** Periodic cleanup of expired and over-quota library items. */
@HiltWorker
class MediaCleanupWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted parameters: WorkerParameters,
        private val retention: RetentionService,
        private val errorReporter: ErrorReporter,
    ) : CoroutineWorker(context, parameters) {
        override suspend fun doWork(): Result =
            try {
                retention.runMaintenance()
                Result.success()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (runAttemptCount >= MAX_ATTEMPTS) {
                    errorReporter.reportError(TAG, "media cleanup failed after $runAttemptCount retries", error)
                    Result.failure()
                } else {
                    errorReporter.reportWarning(TAG, "media cleanup failed, retrying", error)
                    Result.retry()
                }
            }

        companion object {
            private const val TAG = "MediaCleanupWorker"
            private const val MAX_ATTEMPTS = 3
        }
    }
