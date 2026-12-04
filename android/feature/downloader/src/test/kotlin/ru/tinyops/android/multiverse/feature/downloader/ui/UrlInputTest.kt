package ru.tinyops.android.multiverse.feature.downloader.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlInputTest {
    @Test
    fun `keeps url characters and drops the rest`() {
        assertEquals("https://youtu.be/abc", UrlInput.sanitizeInput("https://youtu.be/abc Привет!"))
        assertEquals("https://example.com/a?b=1&c=2%20d", UrlInput.sanitizeInput("https://example.com/a?b=1&c=2%20d"))
        assertEquals("", UrlInput.sanitizeInput("Привет"))
        assertEquals("youtu.be/abc", UrlInput.sanitizeInput("youtu.be/abc"))
    }

    @Test
    fun `extracts a link from pasted text`() {
        assertEquals("https://youtu.be/abc", UrlInput.extract("Look at https://youtu.be/abc now"))
        assertEquals("youtu.be/abc", UrlInput.extract("Look at youtu.be/abc now"))
        assertNull(UrlInput.extract("just some text"))
    }

    @Test
    fun `adds https when the scheme is missing`() {
        assertEquals("https://youtu.be/abc", UrlInput.normalize("youtu.be/abc"))
        assertEquals("https://www.youtube.com/watch?v=abc", UrlInput.normalize("www.youtube.com/watch?v=abc"))
        assertEquals("http://example.com/video", UrlInput.normalize("http://example.com/video"))
        assertEquals("", UrlInput.normalize("Привет"))
    }

    @Test
    fun `link detection requires a dotted host`() {
        assertTrue(UrlInput.looksLikeUrl("youtu.be/abc"))
        assertTrue(UrlInput.looksLikeUrl("https://example.com/video"))
        assertFalse(UrlInput.looksLikeUrl("youtube"))
        assertFalse(UrlInput.looksLikeUrl("https://localhost"))
    }
}
