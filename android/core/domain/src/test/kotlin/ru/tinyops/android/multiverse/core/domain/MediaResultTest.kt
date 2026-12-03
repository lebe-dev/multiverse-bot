package ru.tinyops.android.multiverse.core.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MediaResultTest {
    @Test
    fun `max item size returns the largest item`() {
        val result =
            MediaResult(
                items =
                    listOf(
                        MediaItem(type = MediaType.VIDEO, filePath = "a", size = 100),
                        MediaItem(type = MediaType.PHOTO, filePath = "b", size = 300),
                        MediaItem(type = MediaType.PHOTO, filePath = "c", size = 200),
                    ),
            )

        assertEquals(300, result.maxItemSize)
    }

    @Test
    fun `max item size of an empty result is zero`() {
        assertEquals(0, MediaResult().maxItemSize)
    }

    @Test
    fun `total size sums all items`() {
        val result =
            MediaResult(
                items =
                    listOf(
                        MediaItem(type = MediaType.VIDEO, filePath = "a", size = 100),
                        MediaItem(type = MediaType.VIDEO, filePath = "b", size = 250),
                    ),
            )

        assertEquals(350, result.totalSize)
    }

    @Test
    fun `has video is true for videos and animations`() {
        assertTrue(MediaResult(listOf(MediaItem(MediaType.VIDEO, "a"))).hasVideo)
        assertTrue(MediaResult(listOf(MediaItem(MediaType.ANIMATION, "a"))).hasVideo)
    }

    @Test
    fun `has video is false for photos and audio`() {
        assertFalse(MediaResult(listOf(MediaItem(MediaType.PHOTO, "a"))).hasVideo)
        assertFalse(MediaResult(listOf(MediaItem(MediaType.AUDIO, "a"))).hasVideo)
        assertFalse(MediaResult().hasVideo)
    }

    @Test
    fun `first item returns null for an empty result`() {
        assertNull(MediaResult().firstItem())
        assertTrue(MediaResult().isEmpty)
    }

    @Test
    fun `first item returns the leading item`() {
        val item = MediaItem(MediaType.PHOTO, "a")
        assertEquals(item, MediaResult(listOf(item)).firstItem())
        assertFalse(MediaResult(listOf(item)).hasPhotos.not())
    }
}
