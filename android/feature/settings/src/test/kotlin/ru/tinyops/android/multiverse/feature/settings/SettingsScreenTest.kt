package ru.tinyops.android.multiverse.feature.settings

import androidx.compose.material3.MaterialTheme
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class SettingsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `clean install shows the default toggle states`() {
        setContent()

        scrollTo(SettingsTestTags.DYNAMIC_COLOR)
        compose.onNodeWithTag(SettingsTestTags.DYNAMIC_COLOR).assertIsOn()
        scrollTo(SettingsTestTags.INCLUDE_CAPTION)
        compose.onNodeWithTag(SettingsTestTags.INCLUDE_CAPTION).assertIsOn()
        scrollTo(SettingsTestTags.WIFI_ONLY)
        compose.onNodeWithTag(SettingsTestTags.WIFI_ONLY).assertIsOff()
        scrollTo(SettingsTestTags.INSTAGRAM)
        compose.onNodeWithTag(SettingsTestTags.INSTAGRAM).assertIsOff()
        scrollTo(SettingsTestTags.WATCH_AUTO_DOWNLOAD)
        compose.onNodeWithTag(SettingsTestTags.WATCH_AUTO_DOWNLOAD).assertIsOff()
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

        scrollTo(SettingsTestTags.quality(Quality.P720))
        compose.onNodeWithTag(SettingsTestTags.quality(Quality.P720)).assertIsSelected()

        scrollTo(SettingsTestTags.retention(7))
        compose.onNodeWithTag(SettingsTestTags.retention(7)).assertIsSelected()
    }

    @Test
    fun `clean install selects the built-in player`() {
        setContent()

        scrollTo(SettingsTestTags.player(PlayerMode.BUILT_IN))
        compose.onNodeWithTag(SettingsTestTags.player(PlayerMode.BUILT_IN)).assertIsSelected()
    }

    @Test
    fun `player selection reports the requested mode`() {
        val changes = mutableListOf<String>()
        setContent(callbacks = SettingsCallbacks(onPlayerMode = { changes += "player=${it.value}" }))

        scrollTo(SettingsTestTags.player(PlayerMode.SYSTEM_CHOOSER))
        compose.onNodeWithTag(SettingsTestTags.player(PlayerMode.SYSTEM_CHOOSER)).performClick()

        assertEquals(listOf("player=system_chooser"), changes)
    }

    @Test
    fun `update section exposes only the stable yt-dlp channel`() {
        setContent()

        scrollTo(SettingsTestTags.YTDLP_CHANNEL)

        compose.onNodeWithText("Channel: Stable").assertIsDisplayed()
        compose.onAllNodesWithText("Nightly", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("Master", substring = true).assertCountEquals(0)
    }

    @Test
    fun `instagram cookie row is hidden while the toggle is off`() {
        setContent()

        scrollTo(SettingsTestTags.cookie(Platform.YOUTUBE))

        compose.onAllNodesWithText("Instagram").assertCountEquals(0)
    }

    @Test
    fun `instagram cookie row appears when the toggle is on`() {
        setContent(
            state = SettingsUiState(settings = SettingsUiState().settings.copy(instagramFeaturesEnabled = true)),
        )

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
                    onInstagramFeatures = { changes += "instagram=$it" },
                    onWatchAutoDownload = { changes += "autoDownload=$it" },
                ),
        )

        scrollTo(SettingsTestTags.INSTAGRAM)
        compose.onNodeWithTag(SettingsTestTags.INSTAGRAM).performClick()
        scrollTo(SettingsTestTags.WATCH_AUTO_DOWNLOAD)
        compose.onNodeWithTag(SettingsTestTags.WATCH_AUTO_DOWNLOAD).performClick()

        assertEquals(listOf("instagram=true", "autoDownload=true"), changes)
    }

    @Test
    fun `quality and theme selections report the requested value`() {
        val changes = mutableListOf<String>()
        setContent(
            callbacks =
                SettingsCallbacks(
                    onDefaultQuality = { changes += "quality=${it.apiValue}" },
                    onThemeMode = { changes += "theme=${it.value}" },
                ),
        )

        scrollTo(SettingsTestTags.quality(Quality.P1080))
        compose.onNodeWithTag(SettingsTestTags.quality(Quality.P1080)).performClick()

        scrollTo(SettingsTestTags.theme(ThemeMode.DARK.value))
        compose.onNodeWithTag(SettingsTestTags.theme(ThemeMode.DARK.value)).performClick()

        assertEquals(listOf("quality=1080p", "theme=dark"), changes)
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
                    appVersion = "0.16.0",
                    gitHash = "9eb9afb",
                    callbacks = callbacks,
                )
            }
        }
    }
}
