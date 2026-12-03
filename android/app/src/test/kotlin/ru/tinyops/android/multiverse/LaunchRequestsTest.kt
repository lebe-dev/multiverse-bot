package ru.tinyops.android.multiverse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.tinyops.android.multiverse.ui.navigation.AppDestination
import ru.tinyops.android.multiverse.ui.navigation.LaunchRequests

class LaunchRequestsTest {
    @Test
    fun `update notification opens settings with the updater prompt`() {
        val request = LaunchRequests.from(openUpdater = true, openWatchers = false, openLibrary = false)

        assertEquals(AppDestination.SETTINGS, request?.destination)
        assertEquals(true, request?.openUpdater)
    }

    @Test
    fun `watcher notification opens watchers`() {
        val request = LaunchRequests.from(openUpdater = false, openWatchers = true, openLibrary = false)

        assertEquals(AppDestination.WATCHERS, request?.destination)
        assertEquals(false, request?.openUpdater)
    }

    @Test
    fun `download notification opens library`() {
        val request = LaunchRequests.from(openUpdater = false, openWatchers = false, openLibrary = true)

        assertEquals(AppDestination.LIBRARY, request?.destination)
    }

    @Test
    fun `launcher intent without extras keeps the default destination`() {
        assertNull(LaunchRequests.from(openUpdater = false, openWatchers = false, openLibrary = false))
    }
}
