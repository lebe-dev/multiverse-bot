package ru.tinyops.android.multiverse.core.database.cookies

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.core.database.MultiverseDatabase
import ru.tinyops.android.multiverse.core.database.expectFailure
import ru.tinyops.android.multiverse.core.domain.Platform
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CookieManagerTest {
    private lateinit var database: MultiverseDatabase
    private lateinit var context: Context
    private lateinit var manager: CookieManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database =
            Room.inMemoryDatabaseBuilder(context, MultiverseDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        manager = CookieManager(database.cookieDao(), CookieCrypto(ReversingCookieCipher()), context)
        cookieDirectory().deleteRecursively()
    }

    @After
    fun tearDown() {
        cookieDirectory().deleteRecursively()
        database.close()
    }

    @Test
    fun `saves cookies encrypted and reads them back`() =
        runTest {
            val cookies = cookieData()

            manager.save(Platform.YOUTUBE, cookies)

            assertArrayEquals(cookies, manager.get(Platform.YOUTUBE))
            val stored = database.cookieDao().get(Platform.YOUTUBE.key)
            assertTrue(stored != null && !stored.encryptedData.contentEquals(cookies))
        }

    @Test
    fun `rejects empty and binary data`() =
        runTest {
            expectFailure<InvalidCookieDataException> { manager.save(Platform.YOUTUBE, ByteArray(0)) }
            expectFailure<InvalidCookieDataException> {
                manager.save(Platform.YOUTUBE, byteArrayOf(0, 1, 2, 3))
            }
            assertNull(manager.get(Platform.YOUTUBE))
        }

    @Test
    fun `rejects unsupported platforms`() =
        runTest {
            expectFailure<UnsupportedCookiePlatformException> { manager.save(Platform.GIPHY, cookieData()) }
            expectFailure<UnsupportedCookiePlatformException> { manager.get(Platform.GIPHY) }
        }

    @Test
    fun `lists stored supported platforms`() =
        runTest {
            manager.save(Platform.YOUTUBE, cookieData())
            manager.save(Platform.REDDIT, cookieData())

            assertEquals(listOf(Platform.REDDIT, Platform.YOUTUBE), manager.storedPlatforms())
        }

    @Test
    fun `status reports the stored cookies and detects expiry`() =
        runTest {
            assertNull(manager.status(Platform.YOUTUBE))

            manager.save(Platform.YOUTUBE, cookieData())
            val status = manager.status(Platform.YOUTUBE)
            assertTrue(status != null && !status.expired)

            manager.save(Platform.YOUTUBE, expiredCookieData())
            assertTrue(manager.status(Platform.YOUTUBE)?.expired == true)
        }

    @Test
    fun `materializes a private cookie file`() =
        runTest {
            manager.save(Platform.THREADS, cookieData())

            val file = manager.materialize(Platform.THREADS)

            assertTrue(file != null)
            assertEquals("threads.txt", file?.name)
            assertEquals("cookies", file?.parentFile?.name)
            assertTrue(file?.parentFile?.parentFile == context.noBackupFilesDir)
            assertArrayEquals(cookieData(), file?.readBytes())
        }

    @Test
    fun `materialize returns null without stored cookies`() =
        runTest {
            assertNull(manager.materialize(Platform.INSTAGRAM))
        }

    @Test
    fun `deleting cookies removes the stored row and materialized file`() =
        runTest {
            manager.save(Platform.INSTAGRAM, cookieData())
            val file = manager.materialize(Platform.INSTAGRAM)
            assertTrue(file?.exists() == true)

            manager.delete(Platform.INSTAGRAM)

            assertNull(manager.get(Platform.INSTAGRAM))
            assertFalse(file?.exists() == true)
            assertTrue(manager.storedPlatforms().isEmpty())
        }

    @Test
    fun `saving new cookies discards the materialized copy`() =
        runTest {
            manager.save(Platform.YOUTUBE, cookieData())
            val file = manager.materialize(Platform.YOUTUBE)
            assertTrue(file?.exists() == true)

            manager.save(Platform.YOUTUBE, cookieData())

            assertFalse(file?.exists() == true)
            assertTrue(manager.materialize(Platform.YOUTUBE)?.exists() == true)
        }

    @Test
    fun `clear removes every materialized file`() =
        runTest {
            manager.save(Platform.YOUTUBE, cookieData())
            manager.save(Platform.REDDIT, cookieData())
            manager.materialize(Platform.YOUTUBE)
            manager.materialize(Platform.REDDIT)

            manager.clear()

            assertEquals(0, cookieDirectory().listFiles()?.size ?: 0)
        }

    private fun cookieDirectory(): File = File(context.noBackupFilesDir, "cookies")

    private fun cookieData(): ByteArray =
        (
            "# Netscape HTTP Cookie File\n" +
                ".youtube.com\tTRUE\t/\tTRUE\t1893456000\tPREF\thl=en\n"
        ).toByteArray()

    private fun expiredCookieData(): ByteArray =
        (
            "# Netscape HTTP Cookie File\n" +
                ".youtube.com\tTRUE\t/\tTRUE\t1000000000\tPREF\thl=en\n"
        ).toByteArray()
}
