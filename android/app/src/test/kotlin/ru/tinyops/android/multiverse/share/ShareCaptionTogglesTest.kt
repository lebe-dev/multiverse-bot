package ru.tinyops.android.multiverse.share

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class ShareCaptionTogglesTest {
    @get:Rule
    val compose = createComposeRule()

    private val sharedText = mutableStateOf(FIRST_LINK)

    @Test
    fun `both caption toggles start off`() {
        compose.setContent { CaptionToggles(sharedText.value) }

        compose.onNodeWithTag(SHARE_REMOVE_TITLE_SWITCH_TAG, useUnmergedTree = true).assertIsOff()
        compose.onNodeWithTag(SHARE_REMOVE_EMOJIS_SWITCH_TAG, useUnmergedTree = true).assertIsOff()
        compose.onNodeWithTag(SHARE_REMOVE_TITLE_SWITCH_TAG, useUnmergedTree = true).assertIsEnabled()
        compose.onNodeWithTag(SHARE_REMOVE_EMOJIS_SWITCH_TAG, useUnmergedTree = true).assertIsEnabled()
    }

    @Test
    fun `title removal disables the emoji toggle and keeps its value`() {
        compose.setContent { CaptionToggles(sharedText.value) }

        compose.onNodeWithTag(SHARE_REMOVE_EMOJIS_SWITCH_TAG, useUnmergedTree = true).performClick()
        compose.onNodeWithTag(SHARE_REMOVE_EMOJIS_SWITCH_TAG, useUnmergedTree = true).assertIsOn()

        compose.onNodeWithTag(SHARE_REMOVE_TITLE_SWITCH_TAG, useUnmergedTree = true).performClick()
        compose.onNodeWithTag(SHARE_REMOVE_TITLE_SWITCH_TAG, useUnmergedTree = true).assertIsOn()
        compose.onNodeWithTag(SHARE_REMOVE_EMOJIS_SWITCH_TAG, useUnmergedTree = true).assertIsNotEnabled()
        compose.onNodeWithTag(SHARE_REMOVE_EMOJIS_SWITCH_TAG, useUnmergedTree = true).assertIsOn()

        compose.onNodeWithTag(SHARE_REMOVE_EMOJIS_SWITCH_TAG, useUnmergedTree = true).performClick()
        compose.onNodeWithTag(SHARE_REMOVE_EMOJIS_SWITCH_TAG, useUnmergedTree = true).assertIsOn()
        compose.onNodeWithTag(SHARE_REMOVE_EMOJIS_ROW_TAG, useUnmergedTree = true).performClick()
        compose.onNodeWithTag(SHARE_REMOVE_EMOJIS_SWITCH_TAG, useUnmergedTree = true).assertIsOn()

        compose.onNodeWithTag(SHARE_REMOVE_TITLE_SWITCH_TAG, useUnmergedTree = true).performClick()
        compose.onNodeWithTag(SHARE_REMOVE_TITLE_SWITCH_TAG, useUnmergedTree = true).assertIsOff()
        compose.onNodeWithTag(SHARE_REMOVE_EMOJIS_SWITCH_TAG, useUnmergedTree = true).assertIsEnabled()
        compose.onNodeWithTag(SHARE_REMOVE_EMOJIS_SWITCH_TAG, useUnmergedTree = true).assertIsOn()
    }

    @Test
    fun `both caption toggles reset when a new shared text arrives`() {
        compose.setContent { CaptionToggles(sharedText.value) }

        compose.onNodeWithTag(SHARE_REMOVE_EMOJIS_SWITCH_TAG, useUnmergedTree = true).performClick()
        compose.onNodeWithTag(SHARE_REMOVE_TITLE_SWITCH_TAG, useUnmergedTree = true).performClick()
        compose.onNodeWithTag(SHARE_REMOVE_TITLE_SWITCH_TAG, useUnmergedTree = true).assertIsOn()
        compose.onNodeWithTag(SHARE_REMOVE_EMOJIS_SWITCH_TAG, useUnmergedTree = true).assertIsOn()

        compose.runOnUiThread { sharedText.value = SECOND_LINK }
        compose.waitForIdle()

        compose.onNodeWithTag(SHARE_REMOVE_TITLE_SWITCH_TAG, useUnmergedTree = true).assertIsOff()
        compose.onNodeWithTag(SHARE_REMOVE_EMOJIS_SWITCH_TAG, useUnmergedTree = true).assertIsOff()
        compose.onNodeWithTag(SHARE_REMOVE_EMOJIS_SWITCH_TAG, useUnmergedTree = true).assertIsEnabled()
    }

    @Composable
    private fun CaptionToggles(sharedText: String) {
        MaterialTheme {
            ShareCaptionToggleRows(state = rememberShareCaptionToggleState(sharedText))
        }
    }

    private companion object {
        const val FIRST_LINK = "https://www.threads.com/share/_2vHiZDvL"
        const val SECOND_LINK = "https://www.instagram.com/reel/C1a2b3c4d5e/"
    }
}
