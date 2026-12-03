package ru.tinyops.android.multiverse.ui.navigation

/** Destination requested by a notification tap. */
data class LaunchRequest(
    val destination: AppDestination,
    val openUpdater: Boolean = false,
)

/** Maps notification extras to the destination they open. */
object LaunchRequests {
    fun from(
        openUpdater: Boolean,
        openWatchers: Boolean,
        openLibrary: Boolean,
    ): LaunchRequest? =
        when {
            openUpdater -> LaunchRequest(AppDestination.SETTINGS, openUpdater = true)
            openWatchers -> LaunchRequest(AppDestination.WATCHERS)
            openLibrary -> LaunchRequest(AppDestination.LIBRARY)
            else -> null
        }
}
