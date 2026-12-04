package ru.tinyops.android.multiverse.core.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.core.database.store.RoomMediaLibraryStore
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoomMediaLibraryStoreTest {
    private lateinit var database: MultiverseDatabase
    private lateinit var store: RoomMediaLibraryStore

    private val now: Instant = Instant.parse("2026-12-03T10:00:00Z")

    @Before
    fun setUp() {
        database =
            Room.inMemoryDatabaseBuilder(
                ApplicationProvider.getApplicationContext(),
                MultiverseDatabase::class.java,
            ).allowMainThreadQueries().build()
        store = RoomMediaLibraryStore(database.mediaLibraryDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `saves and reads a full item`() =
        runTest {
            val item =
                media(id = "a", createdAt = now).copy(
                    groupId = "group",
                    thumbPath = "/tmp/a.jpg",
                    mimeType = "video/mp4",
                    width = 1920,
                    height = 1080,
                    durationMs = 42_000,
                    pinned = true,
                    exportedToGallery = true,
                    seen = true,
                )

            store.save(item)

            assertEquals(item, store.get("a"))
            assertEquals(listOf(item), store.all())
        }

    @Test
    fun `observes items newest first`() =
        runTest {
            store.save(media(id = "old", createdAt = now.minusSeconds(60)))
            store.save(media(id = "new", createdAt = now))

            assertEquals(listOf("new", "old"), store.observeAll().first().map { it.id })
        }

    @Test
    fun `deletes expired unpinned items only`() =
        runTest {
            store.save(media(id = "expired", expiresAt = now.minusSeconds(1)))
            store.save(media(id = "fresh", expiresAt = now.plusSeconds(60)))
            store.save(media(id = "pinned", expiresAt = now.minusSeconds(1), pinned = true))
            store.save(media(id = "untimed", expiresAt = null))

            assertEquals(1, store.deleteExpired(now))
            assertEquals(listOf("fresh", "pinned", "untimed"), store.all().map { it.id }.sorted())
        }

    @Test
    fun `updates pin and gallery flags`() =
        runTest {
            store.save(media(id = "a"))

            store.setPinned("a", true)
            store.markExportedToGallery("a")

            val updated = store.get("a")
            assertTrue(updated?.pinned == true)
            assertEquals(true, updated?.exportedToGallery)
        }

    @Test
    fun `marks an item as seen`() =
        runTest {
            store.save(media(id = "a"))

            assertEquals(false, store.get("a")?.seen)
            store.markSeen("a")
            assertEquals(true, store.get("a")?.seen)
        }

    @Test
    fun `sums used bytes`() =
        runTest {
            store.save(media(id = "a", sizeBytes = 100))
            store.save(media(id = "b", sizeBytes = 250))

            assertEquals(350L, store.usedBytes())
            store.delete("a")
            assertEquals(250L, store.usedBytes())
        }

    @Test
    fun `deletes all items while respecting pinned ones`() =
        runTest {
            store.save(media(id = "a"))
            store.save(media(id = "b", pinned = true))

            assertEquals(1, store.deleteAll(includePinned = false))
            assertEquals(listOf("b"), store.all().map { it.id })

            assertEquals(1, store.deleteAll(includePinned = true))
            assertTrue(store.all().isEmpty())
            assertNull(store.get("b"))
        }

    private fun media(
        id: String,
        sizeBytes: Long = 100,
        pinned: Boolean = false,
        expiresAt: Instant? = now.plusSeconds(3_600),
        createdAt: Instant = now,
    ): DownloadedMedia =
        DownloadedMedia(
            id = id,
            sourceUrl = "https://example.com/$id",
            platform = Platform.YOUTUBE,
            title = "Title $id",
            description = "Post $id",
            mediaType = MediaType.VIDEO,
            filePath = "/tmp/$id.mp4",
            sizeBytes = sizeBytes,
            createdAt = createdAt,
            expiresAt = expiresAt,
            pinned = pinned,
        )
}
