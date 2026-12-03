package ru.tinyops.android.multiverse.feature.updater.work

import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.feature.updater.AvailableUpdate
import ru.tinyops.android.multiverse.feature.updater.UpdateCheckResult
import ru.tinyops.android.multiverse.feature.updater.UpdateError
import ru.tinyops.android.multiverse.feature.updater.check.UpdateChecker
import ru.tinyops.android.multiverse.feature.updater.notify.UpdateNotifier
import javax.inject.Inject

/** Result of a background update check. */
sealed interface UpdateCheckOutcome {
    /** Auto-update is off; nothing was requested. */
    data object Skipped : UpdateCheckOutcome

    data object UpToDate : UpdateCheckOutcome

    data class UpdateAvailable(
        val update: AvailableUpdate,
    ) : UpdateCheckOutcome

    data class Failed(
        val error: UpdateError,
    ) : UpdateCheckOutcome
}

/**
 * Runs the background check behind [UpdateCheckWorker].
 *
 * The settings are read at run time so a check that was enqueued before the user
 * disabled auto-update still performs no network request.
 */
class UpdateCheckRunner
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
        private val checker: UpdateChecker,
        private val notifier: UpdateNotifier,
    ) {
        suspend fun run(): UpdateCheckOutcome {
            if (!settingsRepository.current().autoUpdateEnabled) {
                return UpdateCheckOutcome.Skipped
            }
            return when (val result = checker.check()) {
                is UpdateCheckResult.Available -> {
                    notifier.notifyUpdateAvailable(result.update)
                    UpdateCheckOutcome.UpdateAvailable(result.update)
                }
                is UpdateCheckResult.UpToDate -> UpdateCheckOutcome.UpToDate
                is UpdateCheckResult.Failed -> UpdateCheckOutcome.Failed(result.error)
            }
        }
    }
