package ru.tinyops.android.multiverse.core.database.cookies

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4
import java.io.IOException

@RunWith(JUnit4::class)
class CookieCryptoTest {
    private val crypto = CookieCrypto(ReversingCookieCipher())

    @Test
    fun `encrypt prepends a format version`() {
        val blob = crypto.encrypt("hello".toByteArray())

        assertArrayEquals(byteArrayOf(1), blob.copyOfRange(0, 1))
        assertArrayEquals("hello".toByteArray().reversedArray(), blob.copyOfRange(1, blob.size))
    }

    @Test
    fun `decrypt round-trips the plaintext`() {
        val plaintext = "# Netscape HTTP Cookie File\n".toByteArray()

        assertArrayEquals(plaintext, crypto.decrypt(crypto.encrypt(plaintext)))
    }

    @Test
    fun `decrypt rejects an unknown blob version`() {
        try {
            crypto.decrypt(byteArrayOf(9, 1, 2, 3))
            fail("expected an unsupported format failure")
        } catch (error: IOException) {
            assertTrue(error.message?.contains("unsupported") == true)
        }
    }

    @Test
    fun `decrypt rejects an empty blob`() {
        try {
            crypto.decrypt(ByteArray(0))
            fail("expected an unsupported format failure")
        } catch (error: IOException) {
            assertTrue(error.message?.contains("unsupported") == true)
        }
    }
}
