package ru.tinyops.android.multiverse.feature.updater.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import ru.tinyops.android.multiverse.core.domain.ErrorReporter

/**
 * Periodic background check, enqueued only while auto-update is enabled.
 *
 * The host application must expose a [androidx.work.Configuration.Provider] backed by
 * [androidx.hilt.work.HiltWorkerFactory].
 */
@HiltWorker
class UpdateCheckWorker
    @AssistedInject
    constructor(
        @Assisted appContext: Context,
        @Assisted params: WorkerParameters,
        private val runner: UpdateCheckRunner,
        private val errorReporter: ErrorReporter,
    ) : CoroutineWorker(appContext, params) {
        override suspend fun doWork(): Result =
            when (val outcome = runner.run()) {
                is UpdateCheckOutcome.Failed -> {
                    if (runAttemptCount < MAX_ATTEMPTS) {
                        errorReporter.reportWarning(TAG, "update check failed, retrying: ${outcome.error.message}")
                        Result.retry()
                    } else {
                        errorReporter.reportError(
                            TAG,
                            "update check failed after $runAttemptCount retries: ${outcome.error.message}",
                        )
                        Result.success()
                    }
                }
                else -> Result.success()
            }

        private companion object {
            const val TAG = "UpdateCheckWorker"
            const val MAX_ATTEMPTS = 3
        }
    }
