package ru.tinyops.android.multiverse.core.database.cookies

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4
import ru.tinyops.android.multiverse.core.domain.Platform
import java.time.Instant

@RunWith(JUnit4::class)
class NetscapeCookiesTest {
    @Test
    fun `validates Netscape imports for each supported platform`() {
        for (platform in CookieManager.SUPPORTED_PLATFORMS) {
            val row = cookieLine(platform, expiry = 0)
            val valid = "# a comment\r\n#HttpOnly_$row\r\n"
            assertEquals(
                "$header\n$valid",
                NetscapeCookies.prepareImport("\uFEFF$valid".toByteArray(), platform, now).decodeToString(),
            )
            val otherPlatform = if (platform == Platform.YOUTUBE) Platform.REDDIT else Platform.YOUTUBE
            val invalidInputs =
                mapOf(
                    "empty" to byteArrayOf(),
                    "binary" to byteArrayOf(0, 1, 2, 0xFF.toByte()),
                    "invalid UTF-8" to byteArrayOf(0xC3.toByte(), 0x28),
                    "plain text" to "hello world".toByteArray(),
                    "header and comments" to "$header\n# Exported cookies\n".toByteArray(),
                    "truncated row" to "$header\n${row.substringBeforeLast('\t')}\n".toByteArray(),
                    "invalid row after a valid row" to "$row\ncorrupt".toByteArray(),
                    "invalid boolean" to row.replace("\tTRUE\t/", "\twrong\t/").toByteArray(),
                    "invalid expiry" to row.replace("\t0\t", "\tinvalid\t").toByteArray(),
                    "invalid name" to row.replace("\tPREF\t", "\tbad name\t").toByteArray(),
                    "expired" to cookieLine(platform, expiry = now.epochSecond).toByteArray(),
                    "empty value" to row.replace("hl=en", "").toByteArray(),
                    "wrong site" to cookieLine(otherPlatform).toByteArray(),
                    "lookalike site" to cookieLine(platform, domain = ".fake-${platform.key}.com").toByteArray(),
                )
            for ((description, data) in invalidInputs) {
                assertThrows("$platform rejects $description", InvalidCookieDataException::class.java) {
                    NetscapeCookies.prepareImport(data, platform, now)
                }
            }
        }
    }

    @Test
    fun `accepts Threads cookies from supported alternate domains`() {
        for (domain in listOf(".threads.net", ".instagram.com")) {
            val data = "$header\n${cookieLine(Platform.THREADS, domain, name = "sessionid")}\n"
            val imported = NetscapeCookies.prepareImport(data.toByteArray(), Platform.THREADS, now)
            assertEquals(data, imported.decodeToString())
        }
    }

    @Test
    fun `accepts blank and fractional expiry fields and a mix of current and expired cookies`() {
        val current = cookieLine(Platform.REDDIT, name = "reddit_session", expiry = 0)
        val expired = cookieLine(Platform.REDDIT, name = "old", expiry = 1)
        for (expiry in listOf("", "1900000000.125")) {
            val data = "$header\n${current.replace("\t0\t", "\t$expiry\t")}\n$expired\n"
            assertEquals(data, NetscapeCookies.prepareImport(data.toByteArray(), Platform.REDDIT, now).decodeToString())
        }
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

    private val header = "# Netscape HTTP Cookie File"
    private val now = Instant.ofEpochSecond(1_800_000_000)
}
