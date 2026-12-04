package ru.tinyops.android.multiverse.feature.watchers.instagram

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NetscapeCookieReaderTest {
    @Rule
    @JvmField
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `reads matching cookies and skips comments and short lines`() {
        val file = temporaryFolder.newFile("cookies.txt")
        file.writeText(
            """
            # Netscape HTTP Cookie File
            .instagram.com	TRUE	/	TRUE	0	sessionid	abc123
            .instagram.com	TRUE	/	TRUE	0	csrftoken	xyz789
            # comment line
            too	few	fields
            .youtube.com	TRUE	/	TRUE	0	YSC	other
            .instagram.com	TRUE	/	FALSE	0	ds_user_id	12345
            """.trimIndent(),
        )

        val cookies = NetscapeCookieReader.read(file, "instagram.com")

        assertEquals(3, cookies.size)
        assertEquals("abc123", cookies["sessionid"])
        assertEquals("xyz789", cookies["csrftoken"])
        assertEquals("12345", cookies["ds_user_id"])
    }

    @Test
    fun `a missing or short file has no cookies`() {
        val file = temporaryFolder.newFile("empty.txt")
        file.writeText("too\tfew\tfields\n")

        assertTrue(NetscapeCookieReader.read(file, "instagram.com").isEmpty())
    }

    @Test
    fun `reads httpOnly cookies and rejects lookalike domains`() {
        val file = temporaryFolder.newFile("httponly.txt")
        file.writeText(
            """
            # Netscape HTTP Cookie File
            #HttpOnly_.instagram.com	TRUE	/	TRUE	0	sessionid	secret_session
            notinstagram.com	TRUE	/	TRUE	0	sessionid	spoofed
            sub.instagram.com	TRUE	/	TRUE	0	csrftoken	tok123
            """.trimIndent(),
        )

        val cookies = NetscapeCookieReader.read(file, "instagram.com")

        assertEquals(mapOf("sessionid" to "secret_session", "csrftoken" to "tok123"), cookies)
    }

    @Test
    fun `builds the cookie header`() {
        val header = NetscapeCookieReader.header(linkedMapOf("sessionid" to "abc", "csrftoken" to "def"))

        assertEquals("sessionid=abc; csrftoken=def", header)
    }
}
