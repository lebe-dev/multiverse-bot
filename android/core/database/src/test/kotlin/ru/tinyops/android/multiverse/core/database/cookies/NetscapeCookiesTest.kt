package ru.tinyops.android.multiverse.core.database.cookies

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class NetscapeCookiesTest {
    @Test
    fun `accepts a file with the netscape header`() {
        assertTrue(NetscapeCookies.looksLikeNetscape("# Netscape HTTP Cookie File\n".toByteArray()))
    }

    @Test
    fun `accepts a tab-separated cookie line without a header`() {
        assertTrue(NetscapeCookies.looksLikeNetscape(cookieLine().toByteArray()))
    }

    @Test
    fun `rejects empty input`() {
        assertFalse(NetscapeCookies.looksLikeNetscape(ByteArray(0)))
    }

    @Test
    fun `rejects binary data`() {
        assertFalse(NetscapeCookies.looksLikeNetscape(byteArrayOf(0, 1, 2, 0xFF.toByte())))
        assertFalse(NetscapeCookies.looksLikeNetscape(byteArrayOf(0xC3.toByte(), 0x28)))
    }

    @Test
    fun `rejects plain text`() {
        assertFalse(NetscapeCookies.looksLikeNetscape("hello world".toByteArray()))
    }

    @Test
    fun `rejects lines with too few fields`() {
        assertFalse(NetscapeCookies.looksLikeNetscape(".youtube.com\tTRUE\t/\tTRUE\t1893456000\tPREF".toByteArray()))
    }

    @Test
    fun `ignores comment lines before a valid cookie line`() {
        val data = "# a comment\n# another comment\n${cookieLine()}\n"
        assertTrue(NetscapeCookies.looksLikeNetscape(data.toByteArray()))
    }

    private fun cookieLine(): String =
        listOf(".youtube.com", "TRUE", "/", "TRUE", "1893456000", "PREF", "hl=en").joinToString("\t")
}
