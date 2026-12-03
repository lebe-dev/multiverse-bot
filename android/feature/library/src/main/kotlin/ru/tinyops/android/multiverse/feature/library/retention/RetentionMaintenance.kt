package ru.tinyops.android.multiverse.feature.library.retention

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import ru.tinyops.android.multiverse.core.usecase.retention.RetentionService
import ru.tinyops.android.multiverse.core.usecase.retention.StartupSweepReport
import javax.inject.Inject
import javax.inject.Singleton

/** App startup hook for the library storage and the periodic cleanup schedule. */
@Singleton
class RetentionMaintenance
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val retention: RetentionService,
    ) {
        suspend fun onAppStart(): StartupSweepReport {
            val report = retention.startupSweep()
            MediaCleanupScheduler.schedule(context)
            return report
        }
    }
