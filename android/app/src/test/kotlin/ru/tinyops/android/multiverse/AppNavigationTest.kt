package ru.tinyops.android.multiverse

import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.rememberNavController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.ui.navigation.AppDestination
import ru.tinyops.android.multiverse.ui.navigation.MultiverseNavHost

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class AppNavigationTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `bottom navigation reaches all four destinations`() {
        compose.setContent {
            MaterialTheme {
                val navController = rememberNavController()
                MultiverseNavHost(navController = navController) { destination, modifier, _ ->
                    Text(
                        text = destination.route,
                        modifier = modifier.testTag("content_${destination.route}"),
                    )
                }
            }
        }

        compose.onNodeWithTag("content_${AppDestination.DOWNLOAD.route}").assertIsDisplayed()

        listOf(
            AppDestination.LIBRARY,
            AppDestination.WATCHERS,
            AppDestination.SETTINGS,
            AppDestination.DOWNLOAD,
        ).forEach { destination ->
            compose.onNodeWithTag("nav_${destination.route}").performClick()
            compose.onNodeWithTag("content_${destination.route}").assertIsDisplayed()
        }
    }

    @Test
    fun `content can slide the bottom navigation dock away`() {
        lateinit var setChromeVisible: (Boolean) -> Unit
        compose.setContent {
            MaterialTheme {
                val navController = rememberNavController()
                MultiverseNavHost(navController = navController) { destination, modifier, onChromeVisible ->
                    setChromeVisible = onChromeVisible
                    Text(
                        text = destination.route,
                        modifier = modifier.testTag("content_${destination.route}"),
                    )
                }
            }
        }

        compose.onNodeWithTag("nav_${AppDestination.DOWNLOAD.route}").assertIsDisplayed()

        compose.runOnUiThread { setChromeVisible(false) }
        compose.waitForIdle()
        compose.onNodeWithTag("nav_${AppDestination.DOWNLOAD.route}").assertDoesNotExist()

        compose.runOnUiThread { setChromeVisible(true) }
        compose.waitForIdle()
        compose.onNodeWithTag("nav_${AppDestination.DOWNLOAD.route}").assertIsDisplayed()
    }

    @Test
    fun `tapping the selected destination reports a reselect`() {
        val reselects = mutableListOf<AppDestination>()
        compose.setContent {
            MaterialTheme {
                val navController = rememberNavController()
                MultiverseNavHost(
                    navController = navController,
                    onReselect = { reselects += it },
                ) { destination, modifier, _ ->
                    Text(
                        text = destination.route,
                        modifier = modifier.testTag("content_${destination.route}"),
                    )
                }
            }
        }

        compose.onNodeWithTag("nav_${AppDestination.SETTINGS.route}").performClick()
        compose.onNodeWithTag("nav_${AppDestination.SETTINGS.route}").performClick()

        assertEquals(listOf(AppDestination.SETTINGS), reselects)
    }

    @Test
    fun `predictive back slides screens without overlapping`() {
        lateinit var dispatcher: OnBackPressedDispatcher
        compose.setContent {
            MaterialTheme {
                dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
                val navController = rememberNavController()
                MultiverseNavHost(navController = navController) { destination, modifier, _ ->
                    Text(
                        text = destination.route,
                        modifier = modifier.testTag("content_${destination.route}"),
                    )
                }
            }
        }

        compose.onNodeWithTag("nav_${AppDestination.SETTINGS.route}").performClick()
        compose.onNodeWithTag("content_${AppDestination.SETTINGS.route}").assertIsDisplayed()

        compose.runOnUiThread {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_RIGHT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, 0.5f, BackEventCompat.EDGE_RIGHT))
        }
        compose.waitForIdle()

        val downloadBounds =
            compose.onNodeWithTag("content_${AppDestination.DOWNLOAD.route}").fetchSemanticsNode().boundsInRoot
        val settingsBounds =
            compose.onNodeWithTag("content_${AppDestination.SETTINGS.route}").fetchSemanticsNode().boundsInRoot
        assertFalse(
            "Expected DOWNLOAD ($downloadBounds) and SETTINGS ($settingsBounds) not to overlap",
            downloadBounds.overlaps(settingsBounds),
        )

        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithTag("content_${AppDestination.DOWNLOAD.route}").assertIsDisplayed()
    }
}
