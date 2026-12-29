package ru.tinyops.android.multiverse.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.MediaType

class LibraryModelsTest {
    @Test
    fun `ttl badge is pinned when the item is pinned`() {
        val media = testMedia("a", pinned = true, expiresAt = testNow.minusSeconds(60))

        assertEquals(TtlBadge.Pinned, ttlBadge(media, testNow))
    }

    @Test
    fun `ttl badge without expiry has no limit`() {
        assertEquals(TtlBadge.NoLimit, ttlBadge(testMedia("a", expiresAt = null), testNow))
    }

    @Test
    fun `ttl badge is hidden while more than three days remain`() {
        assertEquals(
            TtlBadge.Hidden,
            ttlBadge(testMedia("a", expiresAt = testNow.plusSeconds(6 * 86_400 + 12 * 3_600)), testNow),
        )
        assertEquals(
            TtlBadge.Hidden,
            ttlBadge(testMedia("b", expiresAt = testNow.plusSeconds(4 * 86_400)), testNow),
        )
    }

    @Test
    fun `ttl badge counts whole days left within three days`() {
        assertEquals(
            TtlBadge.DaysLeft(3),
            ttlBadge(testMedia("a", expiresAt = testNow.plusSeconds(3 * 86_400 + 12 * 3_600)), testNow),
        )
        assertEquals(
            TtlBadge.DaysLeft(1),
            ttlBadge(testMedia("b", expiresAt = testNow.plusSeconds(86_400 + 3_600)), testNow),
        )
    }

    @Test
    fun `ttl badge shows expiring soon under one day`() {
        assertEquals(
            TtlBadge.ExpiresSoon,
            ttlBadge(testMedia("a", expiresAt = testNow.plusSeconds(3_600)), testNow),
        )
        assertEquals(
            TtlBadge.ExpiresSoon,
            ttlBadge(testMedia("b", expiresAt = testNow.minusSeconds(1)), testNow),
        )
    }

    @Test
    fun `filters match media kinds`() {
        assertEquals(true, LibraryFilter.VIDEOS.matches(testMedia("a", type = MediaType.VIDEO)))
        assertEquals(true, LibraryFilter.ANIMATIONS.matches(testMedia("b", type = MediaType.ANIMATION)))
        assertEquals(true, LibraryFilter.AUDIO.matches(testMedia("c", type = MediaType.AUDIO)))
        assertEquals(true, LibraryFilter.PHOTOS.matches(testMedia("d", type = MediaType.PHOTO)))
        assertEquals(false, LibraryFilter.VIDEOS.matches(testMedia("e", type = MediaType.AUDIO)))
        assertEquals(true, LibraryFilter.PINNED.matches(testMedia("f", pinned = true)))
        assertEquals(false, LibraryFilter.PINNED.matches(testMedia("g")))
        assertEquals(true, LibraryFilter.ALL.matches(testMedia("h", type = MediaType.PHOTO)))
    }

    @Test
    fun `formats file sizes`() {
        assertEquals("0 B", formatBytes(0))
        assertEquals("999 B", formatBytes(999))
        assertEquals("1 KB", formatBytes(1024))
        assertEquals("1.5 KB", formatBytes(1536))
        assertEquals("2 GB", formatBytes(2L * 1024 * 1024 * 1024))
    }

    @Test
    fun `formats durations`() {
        assertEquals("0:00", formatDuration(0))
        assertEquals("1:05", formatDuration(65_000))
        assertEquals("1:01:05", formatDuration(3_665_000))
    }

    @Test
    fun `groups items downloaded together into one entry`() {
        val items =
            listOf(
                testMedia("a", groupId = "job-1", size = 100),
                testMedia("b", groupId = "job-1", size = 200),
                testMedia("c", size = 300),
            )

        val entries = groupLibraryItems(items)

        assertEquals(2, entries.size)
        assertEquals(listOf("a", "b"), entries[0].items.map { it.id })
        assertTrue(entries[0].isAlbum)
        assertEquals(2, entries[0].count)
        assertEquals(300, entries[0].sizeBytes)
        assertFalse(entries[1].isAlbum)
    }

    @Test
    fun `filter keeps a grouped entry when any item matches`() {
        val state =
            LibraryUiState(
                items =
                    listOf(
                        testMedia("photo", groupId = "job-1", type = MediaType.PHOTO),
                        testMedia("video", groupId = "job-1", type = MediaType.VIDEO),
                    ),
                filter = LibraryFilter.VIDEOS,
            )

        assertEquals(1, state.visibleEntries.size)
        assertEquals(2, state.visibleEntries.single().count)
        assertEquals(listOf("photo", "video"), state.visibleItems.map { it.id })
    }

    @Test
    fun `selection derived properties reflect selected visible entries`() {
        val state =
            LibraryUiState(
                items =
                    listOf(
                        testMedia("a", groupId = "job-1", pinned = true),
                        testMedia("b", groupId = "job-1", pinned = true),
                        testMedia("c", pinned = false),
                    ),
                selectedEntryIds = setOf("group:job-1"),
            )

        assertTrue(state.isSelectionMode)
        assertEquals(listOf("group:job-1"), state.selectedEntries.map { it.id })
        assertEquals(listOf("a", "b"), state.selectedItems.map { it.id })
        assertFalse(state.allVisibleSelected)
        assertTrue(state.allSelectedPinned)

        val allSelected = state.copy(selectedEntryIds = setOf("group:job-1", "item:c"))
        assertTrue(allSelected.allVisibleSelected)
        assertFalse(allSelected.allSelectedPinned)
    }

    @Test
    fun `empty selection is not in selection mode`() {
        val state = LibraryUiState(items = listOf(testMedia("a")))

        assertFalse(state.isSelectionMode)
        assertTrue(state.selectedEntries.isEmpty())
        assertTrue(state.selectedItems.isEmpty())
        assertFalse(state.allVisibleSelected)
        assertFalse(state.allSelectedPinned)

        val nonVisibleSelection = state.copy(selectedEntryIds = setOf("item:missing"))
        assertFalse(nonVisibleSelection.isSelectionMode)
        assertTrue(nonVisibleSelection.selectedEntries.isEmpty())
    }
}
