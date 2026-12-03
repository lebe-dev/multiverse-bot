package ru.tinyops.android.multiverse.feature.downloader.threadsurl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.DownloadError
import kotlin.reflect.KClass

class ThreadsUrlTest {
    @Test
    fun `canonicalizes threads urls without network access`() {
        val cases =
            listOf(
                CanonicalCase(
                    "threads net with user and post",
                    "https://www.threads.net/@user/post/ABC123",
                    expected = "https://www.threads.com/@user/post/ABC123",
                ),
                CanonicalCase(
                    "threads com with user and post",
                    "https://threads.com/@user/post/ABC123",
                    expected = "https://www.threads.com/@user/post/ABC123",
                ),
                CanonicalCase(
                    "trailing slash stripped",
                    "https://www.threads.com/@user/post/ABC123/",
                    expected = "https://www.threads.com/@user/post/ABC123",
                ),
                CanonicalCase(
                    "non-xmt query params stripped",
                    "https://www.threads.com/@user/post/ABC123?igsh=foo",
                    expected = "https://www.threads.com/@user/post/ABC123",
                ),
                CanonicalCase(
                    "xmt query param preserved",
                    "https://www.threads.com/@user/post/ABC123?xmt=AQF0x9&igsh=foo",
                    expected = "https://www.threads.com/@user/post/ABC123?xmt=AQF0x9",
                ),
                CanonicalCase(
                    "short url t code",
                    "https://www.threads.com/t/ABC123",
                    expected = "https://www.threads.com/t/ABC123",
                ),
                CanonicalCase(
                    "short url threads net",
                    "https://threads.net/t/ABC123",
                    expected = "https://www.threads.com/t/ABC123",
                ),
                CanonicalCase(
                    "without scheme",
                    "threads.com/@user/post/ABC123",
                    expected = "https://www.threads.com/@user/post/ABC123",
                ),
                CanonicalCase(
                    "root url with injected media ids",
                    "https://www.threads.com/?xmt=AQG0BLQ&injected_media_ids=%5B%223954841119435301839%22%5D",
                    expected = "https://www.threads.com/t/DbiawtjDKPP?xmt=AQG0BLQ",
                ),
                CanonicalCase(
                    "root url with injected media ids and no xmt",
                    "https://www.threads.com/?injected_media_ids=%5B%223954929350411598284%22%5D",
                    expected = "https://www.threads.com/t/Dbiu0pDDLnM",
                ),
                CanonicalCase(
                    "post url with injected media ids still uses the path",
                    "https://www.threads.com/@user/post/ABC123?injected_media_ids=%5B%223954841119435301839%22%5D",
                    expected = "https://www.threads.com/@user/post/ABC123",
                ),
                CanonicalCase(
                    "share url needs redirect",
                    "https://www.threads.com/share/_1-9exY8p/",
                    expectedError = DownloadError.DownloadFailed::class,
                ),
                CanonicalCase(
                    "error page means the post cannot be shown",
                    "https://www.threads.com/?error=invalid_post",
                    expectedError = DownloadError.ContentUnavailable::class,
                ),
                CanonicalCase(
                    "root url without media ids",
                    "https://www.threads.com/",
                    expectedError = DownloadError.UnsupportedPlatform::class,
                ),
                CanonicalCase(
                    "not a threads url",
                    "https://instagram.com/p/ABC123",
                    expectedError = DownloadError.UnsupportedPlatform::class,
                ),
                CanonicalCase(
                    "bad path format",
                    "https://threads.com/something/else",
                    expectedError = DownloadError.UnsupportedPlatform::class,
                ),
            )

        for (case in cases) {
            if (case.expectedError != null) {
                assertThrows(case.expectedError.java) { ThreadsUrl.canonical(case.input) }
            } else {
                assertEquals(case.name, case.expected, ThreadsUrl.canonical(case.input))
            }
        }
    }

    @Test
    fun `share geometry is reported as needing a redirect`() {
        val error =
            assertThrows(DownloadError.DownloadFailed::class.java) {
                ThreadsUrl.canonical("https://www.threads.com/share/_1-9exY8p/")
            }
        assertTrue(error.message.orEmpty().contains("requires redirect"))
    }

    @Test
    fun `converts media ids into shortcodes`() {
        val cases =
            listOf(
                MediaIdCase("3954841119435301839", "DbiawtjDKPP"),
                MediaIdCase("3954929350411598284", "Dbiu0pDDLnM"),
                MediaIdCase("1", "B"),
            )

        for (case in cases) {
            assertEquals(case.id, case.expected, ThreadsUrl.shortcodeFromMediaId(case.id))
        }

        assertNull(ThreadsUrl.shortcodeFromMediaId("0"))
        assertNull(ThreadsUrl.shortcodeFromMediaId(""))
        assertNull(ThreadsUrl.shortcodeFromMediaId("not-a-number"))
        assertNull(ThreadsUrl.shortcodeFromMediaId("-5"))
    }

    @Test
    fun `extracts the first media id from the injected media ids parameter`() {
        val cases =
            mapOf(
                "[\"3954841119435301839\"]" to "3954841119435301839",
                "[\"111\",\"222\"]" to "111",
                "3954841119435301839" to "3954841119435301839",
                "[]" to null,
                "abc" to null,
                "" to null,
            )

        for ((raw, expected) in cases) {
            assertEquals(expected, ThreadsUrl.mediaIdFromParam(raw))
        }
    }

    @Test
    fun `decodes media ids from shortcodes`() {
        assertEquals("3954841119435301839", ThreadsUrl.mediaIdFromShortcode("DbiawtjDKPP"))
        assertEquals("3954929350411598284", ThreadsUrl.mediaIdFromShortcode("Dbiu0pDDLnM"))
        // Private post codes carry a suffix after the 11 id characters.
        assertEquals("3954841119435301839", ThreadsUrl.mediaIdFromShortcode("DbiawtjDKPPxyzSUFFIX"))

        assertNull(ThreadsUrl.mediaIdFromShortcode(""))
        assertNull(ThreadsUrl.mediaIdFromShortcode("bad!code"))
    }

    @Test
    fun `extracts the shortcode from canonical post urls`() {
        assertEquals("DbiawtjDKPP", ThreadsUrl.shortcode("https://www.threads.com/t/DbiawtjDKPP"))
        assertEquals("DbiawtjDKPP", ThreadsUrl.shortcode("https://www.threads.com/t/DbiawtjDKPP?xmt=abc"))
        assertEquals(
            "Dbiu0pDDLnM",
            ThreadsUrl.shortcode("https://www.threads.com/@user/post/Dbiu0pDDLnM?xmt=abc"),
        )

        assertNull(ThreadsUrl.shortcode("https://www.threads.com/share/abc"))
        assertNull(ThreadsUrl.shortcode("https://example.com/t/abc"))
    }

    @Test
    fun `extracts the share token`() {
        assertEquals("AbC123", ThreadsUrl.shareCode("https://www.threads.com/share/AbC123/?x=1"))
        assertNull(ThreadsUrl.shareCode("https://www.threads.com/t/AbC123"))
    }

    @Test
    fun `recognizes numeric media ids`() {
        assertTrue(ThreadsUrl.isMediaId("3954841119435301839"))
        assertFalse(ThreadsUrl.isMediaId("0"))
        assertFalse(ThreadsUrl.isMediaId(""))
        assertFalse(ThreadsUrl.isMediaId("abc"))
        assertFalse(ThreadsUrl.isMediaId("-1"))
    }

    private data class CanonicalCase(
        val name: String,
        val input: String,
        val expected: String? = null,
        val expectedError: KClass<out DownloadError>? = null,
    )

    private data class MediaIdCase(
        val id: String,
        val expected: String,
    )
}
