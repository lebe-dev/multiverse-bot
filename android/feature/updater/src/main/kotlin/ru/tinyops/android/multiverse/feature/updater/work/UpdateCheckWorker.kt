package ru.tinyops.android.multiverse.feature.updater.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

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
    ) : CoroutineWorker(appContext, params) {
        override suspend fun doWork(): Result {
            val outcome = runner.run()
            return if (outcome is UpdateCheckOutcome.Failed && runAttemptCount < MAX_ATTEMPTS) {
                Result.retry()
            } else {
                Result.success()
            }
        }

        private companion object {
            const val MAX_ATTEMPTS = 3
        }
    }
