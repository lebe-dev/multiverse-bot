package ru.tinyops.android.multiverse.feature.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.PlayerMode
import ru.tinyops.android.multiverse.core.domain.Quality
import ru.tinyops.android.multiverse.core.domain.ThemeMode
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class SettingsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `reset key returns from a subpage to the hub`() {
        val resetKey = mutableStateOf(0)
        compose.setContent {
            MaterialTheme {
                SettingsScreen(
                    state = SettingsUiState(),
                    header = {},
                    appVersion = "0.16.0",
                    gitHash = "9eb9afb",
                    resetHubKey = resetKey.value,
                )
            }
        }

        openHub(SettingsTestTags.HUB_ENGINES)
        compose.onNodeWithTag(SettingsTestTags.SUBPAGE_BACK).assertIsDisplayed()

        compose.runOnIdle { resetKey.value++ }

        compose.onNodeWithTag(SettingsTestTags.SUBPAGE_BACK).assertDoesNotExist()
        compose.onNodeWithTag(SettingsTestTags.HUB_ENGINES).assertIsDisplayed()
    }

    @Test
    fun `cookie highlight request opens the engines subpage and is consumed`() {
        var shown = 0
        compose.setContent {
            MaterialTheme {
                SettingsScreen(
                    state = SettingsUiState(),
                    header = {},
                    appVersion = "0.16.0",
                    gitHash = "9eb9afb",
                    highlightCookie = CookieHighlightRequest(Platform.REDDIT, nonce = 1),
                    onHighlightCookieShown = { shown++ },
                )
            }
        }

        compose.onNodeWithTag(SettingsTestTags.SUBPAGE_BACK).assertIsDisplayed()
        compose.onNodeWithTag(SettingsTestTags.cookie(Platform.REDDIT)).assertExists()
        assertEquals(1, shown)
    }

    @Test
    fun `clean install shows the default toggle states across hub and subpages`() {
        setContent()

        compose.onNodeWithText("Starfield").assertDoesNotExist()

        scrollTo(SettingsTestTags.theme(ThemeMode.SYSTEM))
        compose.onNodeWithTag(SettingsTestTags.theme(ThemeMode.SYSTEM)).assertIsSelected()

        openHub(SettingsTestTags.HUB_DOWNLOADS)
        scrollTo(SettingsTestTags.INCLUDE_CAPTION)
        compose.onNodeWithTag(SettingsTestTags.INCLUDE_CAPTION).assertIsOn()
        scrollTo(SettingsTestTags.WIFI_ONLY)
        compose.onNodeWithTag(SettingsTestTags.WIFI_ONLY).assertIsOff()
        goBack()

        openHub(SettingsTestTags.HUB_ENGINES)
        scrollTo(SettingsTestTags.INSTAGRAM_DOWNLOADS)
        compose.onNodeWithTag(SettingsTestTags.INSTAGRAM_DOWNLOADS).assertIsOn()
        scrollTo(SettingsTestTags.INSTAGRAM_WATCHERS)
        compose.onNodeWithTag(SettingsTestTags.INSTAGRAM_WATCHERS).assertIsOff()
        goBack()

        openHub(SettingsTestTags.HUB_STORAGE)
        scrollTo(SettingsTestTags.WATCH_AUTO_DOWNLOAD)
        compose.onNodeWithTag(SettingsTestTags.WATCH_AUTO_DOWNLOAD).assertIsOff()
        goBack()

        openHub(SettingsTestTags.HUB_SYSTEM)
        scrollTo(SettingsTestTags.AUTO_UPDATE)
        compose.onNodeWithTag(SettingsTestTags.AUTO_UPDATE).assertIsOff()
        scrollTo(SettingsTestTags.BETA_CHANNEL)
        compose.onNodeWithTag(SettingsTestTags.BETA_CHANNEL).assertIsOff()
        scrollTo(SettingsTestTags.SENTRY)
        compose.onNodeWithTag(SettingsTestTags.SENTRY).assertIsOn()
    }

    @Test
    fun `clean install selects the default quality and retention`() {
        setContent()

        openHub(SettingsTestTags.HUB_DOWNLOADS)
        scrollTo(SettingsTestTags.quality(Quality.P720))
        compose.onNodeWithTag(SettingsTestTags.quality(Quality.P720)).assertIsSelected()
        goBack()

        openHub(SettingsTestTags.HUB_STORAGE)
        scrollTo(SettingsTestTags.retention(30))
        compose.onNodeWithTag(SettingsTestTags.retention(30)).assertIsSelected()
    }

    @Test
    fun `clean install selects the built-in player`() {
        setContent()

        openHub(SettingsTestTags.HUB_DOWNLOADS)
        scrollTo(SettingsTestTags.player(PlayerMode.BUILT_IN))
        compose.onNodeWithTag(SettingsTestTags.player(PlayerMode.BUILT_IN)).assertIsSelected()
    }

    @Test
    fun `player selection reports the requested mode`() {
        val changes = mutableListOf<String>()
        setContent(callbacks = SettingsCallbacks(onPlayerMode = { changes += "player=${it.value}" }))

        openHub(SettingsTestTags.HUB_DOWNLOADS)
        scrollTo(SettingsTestTags.player(PlayerMode.SYSTEM_CHOOSER))
        compose.onNodeWithTag(SettingsTestTags.player(PlayerMode.SYSTEM_CHOOSER)).performClick()

        assertEquals(listOf("player=system_chooser"), changes)
    }

    @Test
    fun `update section exposes only the stable yt-dlp channel`() {
        setContent()

        openHub(SettingsTestTags.HUB_SYSTEM)
        scrollTo(SettingsTestTags.YTDLP_CHANNEL)

        compose.onNodeWithText("Channel: Stable").assertIsDisplayed()
        compose.onAllNodesWithText("Nightly", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("Master", substring = true).assertCountEquals(0)
    }

    @Test
    fun `instagram cookie row is hidden while downloads and watchers are off`() {
        setContent(
            state =
                SettingsUiState(
                    settings =
                        SettingsUiState().settings.copy(
                            instagramDownloadsEnabled = false,
                            instagramWatchersEnabled = false,
                        ),
                ),
        )

        openHub(SettingsTestTags.HUB_ENGINES)
        scrollTo(SettingsTestTags.cookie(Platform.YOUTUBE))

        compose.onAllNodesWithText("Instagram").assertCountEquals(0)
    }

    @Test
    fun `expired cookies are labeled as expired`() {
        setContent(
            state =
                SettingsUiState(
                    cookies =
                        listOf(
                            CookiePlatformStatus(
                                platform = Platform.REDDIT,
                                updatedAt = Instant.parse("2026-04-01T00:00:00Z"),
                                expired = true,
                            ),
                        ),
                ),
        )

        openHub(SettingsTestTags.HUB_ENGINES)
        scrollTo(SettingsTestTags.cookie(Platform.REDDIT))

        compose.onNodeWithText("Expired", substring = true).assertIsDisplayed()
    }

    @Test
    fun `instagram cookie row appears when downloads are enabled`() {
        setContent()

        openHub(SettingsTestTags.HUB_ENGINES)
        scrollTo(SettingsTestTags.cookie(Platform.INSTAGRAM))
        compose.onNodeWithTag(SettingsTestTags.cookie(Platform.INSTAGRAM)).assertIsDisplayed()
        compose.onNodeWithText("Instagram").assertIsDisplayed()
    }

    @Test
    fun `toggles report the requested change`() {
        val changes = mutableListOf<String>()
        setContent(
            callbacks =
                SettingsCallbacks(
                    onInstagramDownloads = { changes += "instagramDownloads=$it" },
                    onWatchAutoDownload = { changes += "autoDownload=$it" },
                ),
        )

        openHub(SettingsTestTags.HUB_ENGINES)
        scrollTo(SettingsTestTags.INSTAGRAM_DOWNLOADS)
        compose.onNodeWithTag(SettingsTestTags.INSTAGRAM_DOWNLOADS).performClick()
        goBack()

        openHub(SettingsTestTags.HUB_STORAGE)
        scrollTo(SettingsTestTags.WATCH_AUTO_DOWNLOAD)
        compose.onNodeWithTag(SettingsTestTags.WATCH_AUTO_DOWNLOAD).performClick()

        assertEquals(listOf("instagramDownloads=false", "autoDownload=true"), changes)
    }

    @Test
    fun `enabling instagram watchers asks for confirmation first`() {
        val changes = mutableListOf<Boolean>()
        setContent(callbacks = SettingsCallbacks(onInstagramWatchers = { changes += it }))

        openHub(SettingsTestTags.HUB_ENGINES)
        scrollTo(SettingsTestTags.INSTAGRAM_WATCHERS)
        compose.onNodeWithTag(SettingsTestTags.INSTAGRAM_WATCHERS).performClick()

        compose.onNodeWithText("Enable Instagram watchers?").assertIsDisplayed()
        assertEquals(emptyList<Boolean>(), changes)

        compose.onNodeWithText("Enable").performClick()

        assertEquals(listOf(true), changes)
    }

    @Test
    fun `selecting a download quality reports the requested value`() {
        val changes = mutableListOf<Quality>()
        setContent(callbacks = SettingsCallbacks(onDefaultQuality = { changes += it }))

        openHub(SettingsTestTags.HUB_DOWNLOADS)
        scrollTo(SettingsTestTags.quality(Quality.P1080))
        compose.onNodeWithTag(SettingsTestTags.quality(Quality.P1080)).performClick()

        assertEquals(listOf(Quality.P1080), changes)
    }

    @Test
    fun `selecting a theme reports the requested mode`() {
        val changes = mutableListOf<ThemeMode>()
        setContent(callbacks = SettingsCallbacks(onThemeMode = { changes += it }))

        scrollTo(SettingsTestTags.theme(ThemeMode.DARK))
        compose.onNodeWithTag(SettingsTestTags.theme(ThemeMode.DARK)).performClick()

        assertEquals(listOf(ThemeMode.DARK), changes)
    }

    private fun openHub(tag: String) {
        scrollTo(tag)
        compose.onNodeWithTag(tag).performClick()
    }

    private fun goBack() {
        compose.onNodeWithTag(SettingsTestTags.SUBPAGE_BACK).performClick()
    }

    private fun scrollTo(tag: String) {
        compose.onNodeWithTag(SettingsTestTags.LIST).performScrollToNode(hasTestTag(tag))
    }

    private fun setContent(
        state: SettingsUiState = SettingsUiState(),
        callbacks: SettingsCallbacks = SettingsCallbacks(),
    ) {
        compose.setContent {
            MaterialTheme {
                SettingsScreen(
                    state = state,
                    header = {},
                    appVersion = "0.16.0",
                    gitHash = "9eb9afb",
                    callbacks = callbacks,
                )
            }
        }
    }
}
