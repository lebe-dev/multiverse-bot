package ru.tinyops.android.multiverse.feature.updater.ui

import ru.tinyops.android.multiverse.feature.updater.AvailableUpdate

/** Visible step of the self-updater flow. */
enum class UpdaterPhase {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    DOWNLOADING,
    VERIFYING,
    READY_TO_INSTALL,
    PERMISSION_REQUIRED,
    INSTALLING,
    FAILED,
}

/** State rendered by [UpdateAvailableSheet]. */
data class UpdaterUiState(
    val phase: UpdaterPhase = UpdaterPhase.IDLE,
    val update: AvailableUpdate? = null,
    val downloadedBytes: Long = 0,
    val totalBytes: Long? = null,
    val message: String? = null,
) {
    val isBusy: Boolean
        get() =
            phase == UpdaterPhase.CHECKING ||
                phase == UpdaterPhase.DOWNLOADING ||
                phase == UpdaterPhase.VERIFYING ||
                phase == UpdaterPhase.INSTALLING

    val downloadFraction: Float?
        get() {
            val total = totalBytes ?: return null
            if (total <= 0) {
                return null
            }
            return (downloadedBytes.toFloat() / total).coerceIn(0f, 1f)
        }
}
