package ru.tinyops.android.multiverse.feature.downloader.instagram

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstagramUrlTest {
    @Test
    fun `reads the shortcode of post and reel links`() {
        assertEquals("DgMZMIMiBfB", InstagramUrl.shortcode("https://www.instagram.com/p/DgMZMIMiBfB/"))
        assertEquals("DgMZMIMiBfB", InstagramUrl.shortcode("https://instagram.com/p/DgMZMIMiBfB/?dmpr=1"))
        assertEquals("Cabc_123", InstagramUrl.shortcode("https://www.instagram.com/reel/Cabc_123/"))
        assertEquals("Cabc_123", InstagramUrl.shortcode("https://www.instagram.com/reels/Cabc_123/"))
        assertEquals("Cabc_123", InstagramUrl.shortcode("https://www.instagram.com/tv/Cabc_123/"))
    }

    @Test
    fun `rejects other hosts and paths`() {
        assertNull(InstagramUrl.shortcode("https://www.threads.com/@bob/post/DgMZMIMiBfB"))
        assertNull(InstagramUrl.shortcode("https://www.instagram.com/@bob/"))
        assertNull(InstagramUrl.shortcode("not a url"))
    }

    @Test
    fun `builds the canonical post URL`() {
        assertEquals(
            "https://www.instagram.com/p/DgMZMIMiBfB/",
            InstagramUrl.postUrl("DgMZMIMiBfB"),
        )
        assertEquals(
            "http://localhost:8080/p/ABC/",
            InstagramUrl.postUrl("ABC", "http://localhost:8080/"),
        )
    }
}
