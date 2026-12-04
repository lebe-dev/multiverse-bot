package ru.tinyops.android.multiverse.feature.library

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class LibraryScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `shows ttl badges storage pill and pinned items`() {
        val state =
            LibraryUiState(
                items =
                    listOf(
                        testMedia("fresh"),
                        testMedia("soon", expiresAt = testNow.plusSeconds(2 * 86_400 + 3_600)),
                        testMedia("pinned", pinned = true),
                    ),
                usedBytes = 1024,
                maxBytes = 2048,
                now = testNow,
            )

        setContent(state)

        compose.onAllNodesWithText("6d left").assertCountEquals(0)
        compose.onNodeWithText("2d left").assertIsDisplayed()
        compose.onAllNodesWithText("Pinned").assertCountEquals(1)
        compose.onAllNodesWithContentDescription("Pinned").assertCountEquals(1)
        compose.onNodeWithTag("library_storage_pill").performClick()
        compose.onNodeWithText("1 KB of 2 KB").assertIsDisplayed()
    }

    @Test
    fun `filter chip click reports the selection`() {
        var selected: LibraryFilter? = null
        setContent(
            LibraryUiState(items = listOf(testMedia("a")), now = testNow),
            callbacks = LibraryCallbacks(onFilter = { selected = it }),
        )

        compose.onNodeWithText("Videos").performClick()

        assertEquals(LibraryFilter.VIDEOS, selected)
    }

    @Test
    fun `layout toggle reports list mode`() {
        var selected: LibraryLayout? = null
        setContent(
            LibraryUiState(items = listOf(testMedia("a")), now = testNow),
            callbacks = LibraryCallbacks(onLayout = { selected = it }),
        )

        compose.onNodeWithContentDescription("List").performClick()

        assertEquals(LibraryLayout.LIST, selected)
    }

    @Test
    fun `clean expired button inside storage sheet reports the action`() {
        var cleaned = false
        setContent(
            LibraryUiState(items = listOf(testMedia("a")), now = testNow),
            callbacks = LibraryCallbacks(onCleanExpired = { cleaned = true }),
        )

        compose.onNodeWithTag("library_storage_pill").performClick()
        compose.onNodeWithText("Clean expired").performClick()

        assertEquals(true, cleaned)
    }

    @Test
    fun `delete dialog requires confirmation`() {
        var confirmed = false
        compose.setContent {
            MaterialTheme {
                DeleteMediaDialog(
                    media = testMedia("a"),
                    onConfirm = { confirmed = true },
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithText("Delete this item?").assertIsDisplayed()
        compose.onNodeWithText("Delete now").performClick()

        assertTrue(confirmed)
    }

    @Test
    fun `empty library shows the retention hint`() {
        setContent(LibraryUiState(retentionDays = 7, now = testNow))

        compose.onNodeWithText("Nothing here yet").assertIsDisplayed()
        compose.onNodeWithText("Downloads you keep appear here for 7 days.").assertIsDisplayed()
    }

    private fun setContent(
        state: LibraryUiState,
        callbacks: LibraryCallbacks = LibraryCallbacks(),
    ) {
        compose.setContent {
            MaterialTheme {
                LibraryScreen(state = state, header = {}, callbacks = callbacks)
            }
        }
    }
}
