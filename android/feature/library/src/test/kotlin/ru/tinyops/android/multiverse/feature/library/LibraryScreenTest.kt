package ru.tinyops.android.multiverse.feature.library

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.core.domain.MediaType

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
    fun `shows the unseen dot only on untouched videos`() {
        setContent(
            LibraryUiState(
                items =
                    listOf(
                        testMedia("new"),
                        testMedia("old", seen = true),
                        testMedia("audio", type = MediaType.AUDIO),
                    ),
                now = testNow,
            ),
        )

        compose.onAllNodesWithTag("library_unseen_dot", useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun `groups a download into one card with its item count`() {
        val seen = mutableListOf<String>()
        setContent(
            LibraryUiState(
                items =
                    listOf(
                        testMedia("a", groupId = "job-1", type = MediaType.PHOTO),
                        testMedia("b", groupId = "job-1", type = MediaType.PHOTO),
                    ),
                now = testNow,
            ),
            callbacks = LibraryCallbacks(onSeen = { seen += it.id }),
        )

        compose.onNodeWithText("2 items").assertIsDisplayed()
        compose.onAllNodesWithText("Item a").assertCountEquals(1)
        compose.onNodeWithText("Item a").performClick()

        assertEquals(listOf("a"), seen)
    }

    @Test
    fun `tapping a card or its menu reports the item as seen`() {
        val seen = mutableListOf<String>()
        setContent(
            LibraryUiState(items = listOf(testMedia("a")), now = testNow),
            callbacks = LibraryCallbacks(onSeen = { seen += it.id }),
        )

        compose.onNodeWithText("Item a").performClick()
        compose.onNodeWithContentDescription("More actions").performClick()

        assertEquals(listOf("a", "a"), seen)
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
    fun `scrolling down collapses the top controls and returning restores them`() {
        val items = (1..30).map { testMedia("item$it") }
        setContent(LibraryUiState(items = items, now = testNow))

        compose.onNodeWithTag("library_storage_pill").assertIsDisplayed()

        compose.onNodeWithTag("library_grid").performScrollToIndex(20)
        compose.waitForIdle()
        compose.onNodeWithTag("library_storage_pill").assertDoesNotExist()
        compose.onNodeWithText("Videos").assertIsDisplayed()

        compose.onNodeWithTag("library_grid").performScrollToIndex(0)
        compose.waitForIdle()
        compose.onNodeWithTag("library_storage_pill").assertIsDisplayed()
    }

    @Test
    fun `collapsing the header moves the grid without resizing it every frame`() {
        val items = (1..30).map { testMedia("item$it") }
        setContent(LibraryUiState(items = items, now = testNow))
        val grid = compose.onNodeWithTag("library_grid")
        val expandedHeight = grid.fetchSemanticsNode().size.height

        compose.mainClock.autoAdvance = false
        try {
            grid.performScrollToIndex(20)
            compose.mainClock.advanceTimeBy(64)
            val start = grid.fetchSemanticsNode()
            val movingHeight = start.size.height
            val movingTop = start.positionInRoot.y

            compose.mainClock.advanceTimeBy(64)
            val later = grid.fetchSemanticsNode()

            assertTrue(movingHeight > expandedHeight)
            assertEquals(movingHeight, later.size.height)
            assertTrue(later.positionInRoot.y < movingTop)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun `scrolling to the bottom boundary keeps top controls collapsed`() {
        val items = (1..30).map { testMedia("item$it") }
        var chromeVisible = true
        compose.setContent {
            MaterialTheme {
                LibraryScreen(
                    state = LibraryUiState(items = items, now = testNow),
                    header = {},
                    onChromeVisibilityChanged = { chromeVisible = it },
                )
            }
        }

        compose.onNodeWithTag("library_grid").performScrollToIndex(29)
        compose.waitForIdle()
        assertFalse(chromeVisible)
        compose.onNodeWithTag("library_storage_pill").assertDoesNotExist()

        compose.onNodeWithTag("library_grid").performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertFalse(chromeVisible)
        compose.onNodeWithTag("library_storage_pill").assertDoesNotExist()

        compose.onNodeWithTag("library_grid").performTouchInput { swipeDown() }
        compose.waitForIdle()
        assertTrue(chromeVisible)
        compose.onNodeWithTag("library_storage_pill").assertIsDisplayed()
    }

    @Test
    fun `scrolling down on a non-scrollable list keeps top controls visible`() {
        val items = listOf(testMedia("only"))
        setContent(LibraryUiState(items = items, now = testNow))

        compose.onNodeWithTag("library_grid").performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.onNodeWithTag("library_storage_pill").assertIsDisplayed()
    }

    @Test
    fun `reversing a list scroll restores the top controls away from the first item`() {
        val items = (1..50).map { testMedia("item$it") }
        setContent(LibraryUiState(items = items, layout = LibraryLayout.LIST, now = testNow))

        val list = compose.onNodeWithTag("library_list")
        list.performScrollToIndex(30)
        compose.onNodeWithTag("library_storage_pill").assertDoesNotExist()

        list.performTouchInput { swipeDown(endY = centerY) }

        compose.onNodeWithTag("library_storage_pill").assertIsDisplayed()
        compose.onNodeWithText("Videos").assertIsDisplayed()
        compose.onNodeWithText("Item item1").assertDoesNotExist()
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
    fun `delete all videos requires confirmation`() {
        var deletedAll = false
        setContent(
            LibraryUiState(items = listOf(testMedia("a")), now = testNow),
            callbacks = LibraryCallbacks(onDeleteAllVideos = { deletedAll = true }),
        )

        compose.onNodeWithTag("library_storage_pill").performClick()
        compose.onNodeWithText("Delete all videos").performClick()
        compose.onNodeWithText("Delete all videos?").assertIsDisplayed()
        compose.onNodeWithText("Delete all").performClick()

        assertTrue(deletedAll)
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
