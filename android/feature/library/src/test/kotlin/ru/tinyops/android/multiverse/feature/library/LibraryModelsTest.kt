package ru.tinyops.android.multiverse.feature.library

import org.junit.Assert.assertEquals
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
}
