package ru.tinyops.android.multiverse.feature.updater.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.collect
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/** Enqueues and cancels the periodic update check. */
interface UpdateWorkEnqueuer {
    fun enqueuePeriodic()

    fun cancelPeriodic()
}

/** [UpdateWorkEnqueuer] backed by [WorkManager]. */
class WorkManagerUpdateEnqueuer
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : UpdateWorkEnqueuer {
        private val workManager: WorkManager = WorkManager.getInstance(context)

        override fun enqueuePeriodic() {
            workManager.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                periodicRequest(),
            )
        }

        override fun cancelPeriodic() {
            workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
        }

        companion object {
            const val UNIQUE_WORK_NAME = "multiverse-update-check"
            const val CHECK_INTERVAL_HOURS = 24L

            fun periodicRequest(): PeriodicWorkRequest =
                PeriodicWorkRequestBuilder<UpdateCheckWorker>(CHECK_INTERVAL_HOURS, TimeUnit.HOURS)
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build(),
                    )
                    .build()
        }
    }

/**
 * Keeps the periodic work in sync with the auto-update setting.
 *
 * Nothing is enqueued while auto-update is off, so a disabled updater performs no
 * background network requests.
 */
class UpdateScheduler(
    private val enqueuer: UpdateWorkEnqueuer,
) {
    fun sync(enabled: Boolean) {
        if (enabled) {
            enqueuer.enqueuePeriodic()
        } else {
            enqueuer.cancelPeriodic()
        }
    }

    /** Applies the setting now and on every later change. */
    suspend fun observe(settings: SettingsRepository) {
        settings.settings.collect { sync(it.autoUpdateEnabled) }
    }

    /** Applies the current setting once, for startup. */
    suspend fun syncCurrent(settings: SettingsRepository) {
        sync(settings.current().autoUpdateEnabled)
    }
}
