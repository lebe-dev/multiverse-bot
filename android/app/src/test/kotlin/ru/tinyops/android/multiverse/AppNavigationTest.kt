package ru.tinyops.android.multiverse

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.rememberNavController
import org.junit.Assert.assertEquals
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
}
