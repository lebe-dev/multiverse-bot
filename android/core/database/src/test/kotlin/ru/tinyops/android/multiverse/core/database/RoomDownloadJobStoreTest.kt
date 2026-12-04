package ru.tinyops.android.multiverse.core.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.core.database.store.RoomDownloadJobStore
import ru.tinyops.android.multiverse.core.domain.DownloadJob
import ru.tinyops.android.multiverse.core.domain.DownloadMode
import ru.tinyops.android.multiverse.core.domain.DownloadStatus
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.Quality
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoomDownloadJobStoreTest {
    private lateinit var database: MultiverseDatabase
    private lateinit var store: RoomDownloadJobStore

    private val now: Instant = Instant.parse("2026-12-03T10:00:00Z")

    @Before
    fun setUp() {
        database =
            Room.inMemoryDatabaseBuilder(
                ApplicationProvider.getApplicationContext(),
                MultiverseDatabase::class.java,
            ).allowMainThreadQueries().build()
        store = RoomDownloadJobStore(database.downloadJobDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `saves and observes all jobs`() =
        runTest {
            store.save(job("done", DownloadStatus.COMPLETED, createdAt = now.minusSeconds(60)))
            store.save(job("queued", DownloadStatus.QUEUED, createdAt = now))

            assertEquals(listOf("queued", "done"), store.observeAll().first().map { it.id })
        }

    @Test
    fun `active jobs exclude finished ones`() =
        runTest {
            store.save(job("queued", DownloadStatus.QUEUED, createdAt = now.minusSeconds(30)))
            store.save(job("running", DownloadStatus.RUNNING, createdAt = now.minusSeconds(20)))
            store.save(job("completed", DownloadStatus.COMPLETED, createdAt = now.minusSeconds(10)))
            store.save(job("failed", DownloadStatus.FAILED, createdAt = now))

            assertEquals(listOf("queued", "running"), store.observeActive().first().map { it.id })
            assertEquals(listOf("queued", "running"), store.active().map { it.id })
        }

    @Test
    fun `updates progress and status`() =
        runTest {
            store.save(job("job", DownloadStatus.QUEUED))

            store.updateProgress("job", 42, DownloadStatus.RUNNING)

            val updated = store.active().single()
            assertEquals(42, updated.progress)
            assertEquals(DownloadStatus.RUNNING, updated.status)
        }

    @Test
    fun `deletes only completed jobs`() =
        runTest {
            store.save(job("completed", DownloadStatus.COMPLETED))
            store.save(job("failed", DownloadStatus.FAILED))
            store.save(job("queued", DownloadStatus.QUEUED))

            assertEquals(1, store.deleteCompleted())
            assertEquals(setOf("failed", "queued"), store.observeAll().first().map { it.id }.toSet())
        }

    @Test
    fun `saves all job fields and deletes`() =
        runTest {
            val failed =
                job("job", DownloadStatus.FAILED).copy(
                    mode = DownloadMode.AUDIO,
                    quality = Quality.P1080,
                    progress = 100,
                    errorKind = "content-unavailable",
                    errorMessage = "gone",
                )

            store.save(failed)
            assertEquals(failed, store.observeAll().first().single())

            store.delete("job")
            assertTrue(store.observeAll().first().isEmpty())
        }

    private fun job(
        id: String,
        status: DownloadStatus,
        createdAt: Instant = now,
    ): DownloadJob =
        DownloadJob(
            id = id,
            sourceUrl = "https://example.com/$id",
            platform = Platform.INSTAGRAM,
            mode = DownloadMode.VIDEO,
            quality = Quality.P720,
            status = status,
            title = "Title $id",
            createdAt = createdAt,
            updatedAt = createdAt,
        )
}
