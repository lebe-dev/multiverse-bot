package ru.tinyops.android.multiverse.feature.downloader.threadsandroid

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.Platform
import java.io.File
import java.util.Base64

class ThreadsSessionTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `preserves literal plus signs in sessionid and strips HttpOnly prefix`() =
        runTest {
            val file = tempFolder.newFile("threads.txt")
            file.writeText(
                """
                # Netscape HTTP Cookie File
                #HttpOnly_.threads.net	TRUE	/	TRUE	0	sessionid	12345%3Aabc+def%3A99
                .threads.net	TRUE	/	TRUE	0	ds_user_id	12345
                .threads.net	TRUE	/	TRUE	0	mid	mid-value
                """.trimIndent(),
            )
            val loader = ThreadsSessionLoader(materializerFor(file))

            val session = loader.load()

            assertEquals("12345", session.userId)
            assertEquals("mid-value", session.mid)
            val encoded = session.authorization.removePrefix("Bearer IGT:2:")
            val payload = String(Base64.getDecoder().decode(encoded))
            assertTrue(payload.contains("\"sessionid\":\"12345:abc+def:99\""))
        }

    @Test
    fun `rejects missing cookies as NotImplemented`() =
        runTest {
            val loader = ThreadsSessionLoader(materializerFor(null))

            val error = runCatching { loader.load() }.exceptionOrNull()

            assertTrue(error is DownloadError.NotImplemented)
        }

    private fun materializerFor(file: File?): CookieMaterializer =
        object : CookieMaterializer {
            override suspend fun materialize(platform: Platform): File? = file

            override suspend fun clear() = Unit
        }
}
