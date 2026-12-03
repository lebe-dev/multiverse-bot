package ru.tinyops.android.multiverse.feature.downloader.ytdlp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.Quality

class YtDlpFormatsTest {
    @Test
    fun `normalizes threads com to threads net`() {
        assertEquals(
            "https://www.threads.net/@user/post/abc123",
            normalizeUrl("https://www.threads.com/@user/post/abc123"),
        )
    }

    @Test
    fun `keeps threads net links unchanged`() {
        assertEquals(
            "https://www.threads.net/@user/post/abc123",
            normalizeUrl("https://www.threads.net/@user/post/abc123"),
        )
    }

    @Test
    fun `keeps youtube links unchanged`() {
        assertEquals(
            "https://www.youtube.com/watch?v=abc",
            normalizeUrl("https://www.youtube.com/watch?v=abc"),
        )
    }

    @Test
    fun `caps quality at the requested height`() {
        assertTrue(qualityFormat(Quality.P360).contains("height<=360"))
        assertTrue(qualityFormat(Quality.P480).contains("height<=480"))
        assertTrue(qualityFormat(Quality.P720).contains("height<=720"))
        assertTrue(qualityFormat(Quality.P1080).contains("height<=1080"))
    }

    @Test
    fun `caps width as well so vertical media matches`() {
        for (quality in listOf(Quality.P360, Quality.P480, Quality.P720, Quality.P1080)) {
            val selector = qualityFormat(quality)
            assertTrue(selector, selector.contains("width<="))
            assertTrue(selector, selector.contains("best[ext=mp4]"))
        }
    }

    @Test
    fun `produces a distinct selector per quality`() {
        assertNotEquals(qualityFormat(Quality.P360), qualityFormat(Quality.P720))
        assertNotEquals(qualityFormat(Quality.P720), qualityFormat(Quality.P1080))
        assertEquals(FORMAT_BEST, qualityFormat(Quality.BEST))
    }

    @Test
    fun `prefers m4a audio without video`() {
        assertTrue(FORMAT_AUDIO.contains("bestaudio"))
        assertTrue(FORMAT_AUDIO.contains("ext=m4a"))
        assertTrue(selectorFor(YtDlpFormat.Audio) == FORMAT_AUDIO)
    }

    @Test
    fun `selects best mp4 video for the best format`() {
        assertTrue(FORMAT_BEST.contains("bestvideo[ext=mp4]"))
        assertEquals(FORMAT_BEST, selectorFor(YtDlpFormat.Best))
    }

    @Test
    fun `selects the quality selector for video formats`() {
        assertEquals(qualityFormat(Quality.P480), selectorFor(YtDlpFormat.Video(Quality.P480)))
        assertFalse(selectorFor(YtDlpFormat.Video(Quality.P480)).contains("bestaudio[ext=m4a]/bestaudio"))
    }
}
