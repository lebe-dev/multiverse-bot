package ru.tinyops.android.multiverse.feature.downloader.detector

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.Platform

class SharedTextUrlExtractorTest {
    private val detector = RegexPlatformDetector()

    @Test
    fun `extracts the first url from plain and titled text`() {
        val cases =
            mapOf(
                "https://youtube.com/watch?v=abc" to "https://youtube.com/watch?v=abc",
                "check this https://example.com/video" to "https://example.com/video",
                "https://example.com/video is cool" to "https://example.com/video",
                "http://example.com/path" to "http://example.com/path",
                "Look at this\nhttps://www.threads.com/@user/post/ABC123" to
                    "https://www.threads.com/@user/post/ABC123",
                "  https://example.com  " to "https://example.com",
                "https://first.com https://second.com" to "https://first.com",
            )

        for ((text, expected) in cases) {
            assertEquals(expected, SharedTextUrlExtractor.firstUrl(text))
        }
    }

    @Test
    fun `returns null when the text has no url`() {
        assertNull(SharedTextUrlExtractor.firstUrl("just some text"))
        assertNull(SharedTextUrlExtractor.firstUrl("   "))
        assertNull(SharedTextUrlExtractor.firstUrl(""))
    }

    @Test
    fun `strips punctuation that follows the url`() {
        assertEquals(
            "https://youtu.be/abc",
            SharedTextUrlExtractor.firstUrl("Watch this: https://youtu.be/abc)."),
        )
        assertEquals(
            "https://www.reddit.com/r/golang/comments/1abc2de/my_post/",
            SharedTextUrlExtractor.firstUrl("\"https://www.reddit.com/r/golang/comments/1abc2de/my_post/\""),
        )
    }

    @Test
    fun `first supported url skips platforms the detector does not know`() {
        val text = "https://example.com/video and https://www.instagram.com/reel/ABC123/"

        assertEquals(
            "https://www.instagram.com/reel/ABC123/",
            SharedTextUrlExtractor.firstSupportedUrl(text, detector),
        )
    }

    @Test
    fun `first supported url respects platform gating`() {
        val text = "https://www.instagram.com/reel/ABC123/ and https://youtu.be/abc"
        val gated = RegexPlatformDetector { it != Platform.INSTAGRAM }

        assertEquals("https://youtu.be/abc", SharedTextUrlExtractor.firstSupportedUrl(text, gated))
    }

    @Test
    fun `first supported url is null without a supported platform`() {
        assertNull(SharedTextUrlExtractor.firstSupportedUrl("https://example.com/video", detector))
    }
}
