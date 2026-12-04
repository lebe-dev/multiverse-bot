package ru.tinyops.android.multiverse.core.database.cookies

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4
import ru.tinyops.android.multiverse.core.domain.Platform
import java.time.Instant

@RunWith(JUnit4::class)
class NetscapeCookiesTest {
    @Test
    fun `accepts a file with the netscape header`() {
        assertTrue(NetscapeCookies.looksLikeNetscape("# Netscape HTTP Cookie File\n".toByteArray()))
    }

    @Test
    fun `accepts a tab-separated cookie line without a header`() {
        assertTrue(NetscapeCookies.looksLikeNetscape(cookieLine(Platform.YOUTUBE).toByteArray()))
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
        val data = "# a comment\n# another comment\n${cookieLine(Platform.YOUTUBE)}\n"
        assertTrue(NetscapeCookies.looksLikeNetscape(data.toByteArray()))
    }

    @Test
    fun `is expired when every persistent cookie is in the past`() {
        val data = cookieLine(platform = Platform.INSTAGRAM, expiry = 1_700_000_000).toByteArray()

        assertTrue(NetscapeCookies.isExpired(data, Platform.INSTAGRAM, now = Instant.ofEpochSecond(1_800_000_000)))
        assertFalse(NetscapeCookies.isExpired(data, Platform.INSTAGRAM, now = Instant.ofEpochSecond(1_600_000_000)))
    }

    @Test
    fun `is not expired while a session cookie is present`() {
        val expired = cookieLine(platform = Platform.INSTAGRAM, expiry = 1_700_000_000)
        val session = cookieLine(platform = Platform.INSTAGRAM, name = "SESSION", expiry = 0)
        val data = "$expired\n$session\n".toByteArray()

        assertFalse(NetscapeCookies.isExpired(data, Platform.INSTAGRAM, now = Instant.ofEpochSecond(1_800_000_000)))
    }

    @Test
    fun `http only lines count towards the expiry`() {
        val data =
            cookieLine(
                platform = Platform.INSTAGRAM,
                domain = "#HttpOnly_.instagram.com",
                expiry = 1_700_000_000,
            ).toByteArray()

        assertTrue(NetscapeCookies.isExpired(data, Platform.INSTAGRAM, now = Instant.ofEpochSecond(1_800_000_000)))
    }

    @Test
    fun `expired auth cookie wins over a valid helper cookie`() {
        val auth = cookieLine(platform = Platform.REDDIT, name = "reddit_session", expiry = 1_700_000_000)
        val helper = cookieLine(platform = Platform.REDDIT, name = "loid", expiry = 1_900_000_000)
        val data = "$auth\n$helper\n".toByteArray()

        assertTrue(NetscapeCookies.isExpired(data, Platform.REDDIT, now = Instant.ofEpochSecond(1_800_000_000)))
    }

    @Test
    fun `valid auth cookie wins over an expired helper cookie`() {
        val auth = cookieLine(platform = Platform.REDDIT, name = "reddit_session", expiry = 1_900_000_000)
        val helper = cookieLine(platform = Platform.REDDIT, name = "loid", expiry = 1_700_000_000)
        val data = "$auth\n$helper\n".toByteArray()

        assertFalse(NetscapeCookies.isExpired(data, Platform.REDDIT, now = Instant.ofEpochSecond(1_800_000_000)))
    }

    @Test
    fun `invalid data is not reported as expired`() {
        assertFalse(NetscapeCookies.isExpired("hello".toByteArray(), Platform.REDDIT))
        assertFalse(NetscapeCookies.isExpired(ByteArray(0), Platform.REDDIT))
    }

    private fun cookieLine(
        platform: Platform,
        domain: String = ".${platform.key}.com",
        name: String = "PREF",
        expiry: Long = 1_893_456_000,
    ): String = listOf(domain, "TRUE", "/", "TRUE", expiry.toString(), name, "hl=en").joinToString("\t")
}
