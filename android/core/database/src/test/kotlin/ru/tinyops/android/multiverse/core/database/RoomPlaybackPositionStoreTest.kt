package ru.tinyops.android.multiverse.core.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.core.database.entity.DownloadedMediaEntity
import ru.tinyops.android.multiverse.core.database.store.RoomPlaybackPositionStore
import ru.tinyops.android.multiverse.core.database.store.toEntity
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoomPlaybackPositionStoreTest {
    private lateinit var database: MultiverseDatabase
    private lateinit var store: RoomPlaybackPositionStore

    private val now: Instant = Instant.parse("2026-12-03T10:00:00Z")

    @Before
    fun setUp() {
        database =
            Room.inMemoryDatabaseBuilder(
                ApplicationProvider.getApplicationContext(),
                MultiverseDatabase::class.java,
            ).allowMainThreadQueries().build()
        store = RoomPlaybackPositionStore(database.playbackPositionDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `saves and reads a position`() =
        runTest {
            database.mediaLibraryDao().upsert(media("a"))

            assertNull(store.position("a"))
            store.save("a", 42_000, now)
            assertEquals(42_000L, store.position("a"))

            store.save("a", 90_000, now.plusSeconds(1))
            assertEquals(90_000L, store.position("a"))
        }

    @Test
    fun `clears a position`() =
        runTest {
            database.mediaLibraryDao().upsert(media("a"))
            store.save("a", 42_000, now)

            store.clear("a")

            assertNull(store.position("a"))
        }

    @Test
    fun `removes the position together with its library item`() =
        runTest {
            database.mediaLibraryDao().upsert(media("a"))
            store.save("a", 42_000, now)

            database.mediaLibraryDao().delete("a")

            assertNull(store.position("a"))
        }

    private fun media(id: String): DownloadedMediaEntity =
        DownloadedMedia(
            id = id,
            sourceUrl = "https://example.com/$id",
            platform = Platform.YOUTUBE,
            title = "Title $id",
            mediaType = MediaType.VIDEO,
            filePath = "/tmp/$id.mp4",
            createdAt = now,
        ).toEntity()
}
