package ru.tinyops.android.multiverse.core.usecase.retention

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.MediaLibraryStore
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RetentionServiceTest {
    private val now: Instant = Instant.parse("2026-12-03T10:00:00Z")

    @Test
    fun `expiry is counted from the download time`() =
        runTest {
            val service = service()

            assertEquals(now.plusSeconds(30 * 86_400), service.expiryFor(now))
        }

    @Test
    fun `uses the configured retention period`() =
        runTest {
            val settings = FakeSettings(AppSettings(retentionDays = 3))
            val service = service(settings = settings)

            assertEquals(now.plusSeconds(3 * 86_400), service.expiryFor(now))
            assertEquals(now.plusSeconds(3 * 86_400), service.defaultExpiry())
        }

    @Test
    fun `clean expired removes unpinned expired items and their files`() =
        runTest {
            val store =
                FakeLibraryStore(
                    media("expired", expiresAt = now.minusSeconds(1)),
                    media("fresh", expiresAt = now.plusSeconds(60)),
                    media("pinned", expiresAt = now.minusSeconds(1), pinned = true),
                )
            val files = FakeFileStore(store.items.values)
            val service = service(store = store, files = files)

            assertEquals(1, service.cleanExpiredNow())

            assertEquals(setOf("fresh", "pinned"), store.items.keys)
            assertTrue(files.deleted.contains("/library/expired/video.mp4"))
            assertTrue(files.deleted.contains("/library/expired/thumb.jpg"))
            assertTrue(files.deletedDirectories.contains("expired"))
        }

    @Test
    fun `pinned items are exempt from ttl cleanup and quota eviction`() =
        runTest {
            val store =
                FakeLibraryStore(
                    media("pinned-old", expiresAt = now.minusSeconds(30), pinned = true),
                    media("free-a", expiresAt = now.plusSeconds(10), size = 80),
                    media("free-b", expiresAt = now.plusSeconds(20), size = 80),
                )
            val service = service(store = store)

            service.cleanExpiredNow()
            assertEquals(3, store.items.size)

            assertEquals(1, service.enforceQuota(maxBytes = 100))

            assertEquals(setOf("pinned-old", "free-b"), store.items.keys)
        }

    @Test
    fun `quota eviction removes the oldest expiry first`() =
        runTest {
            val store =
                FakeLibraryStore(
                    media("newest", expiresAt = now.plusSeconds(30), size = 60),
                    media("oldest", expiresAt = now.plusSeconds(10), size = 60),
                    media("middle", expiresAt = now.plusSeconds(20), size = 60),
                )
            val service = service(store = store)

            assertEquals(2, service.enforceQuota(maxBytes = 60))

            assertEquals(setOf("newest"), store.items.keys)
        }

    @Test
    fun `quota eviction keeps items when the library already fits`() =
        runTest {
            val store = FakeLibraryStore(media("a", expiresAt = now.plusSeconds(10), size = 40))
            val service = service(store = store)

            assertEquals(0, service.enforceQuota(maxBytes = 100))
            assertEquals(1, store.items.size)
        }

    @Test
    fun `clear all unpinned keeps pinned items`() =
        runTest {
            val store =
                FakeLibraryStore(
                    media("pinned", pinned = true),
                    media("free-a"),
                    media("free-b"),
                )
            val service = service(store = store)

            assertEquals(2, service.clearAllUnpinned())
            assertEquals(setOf("pinned"), store.items.keys)
        }

    @Test
    fun `delete all videos keeps other media types`() =
        runTest {
            val store =
                FakeLibraryStore(
                    media("video"),
                    media("pinned-video", pinned = true),
                    media("audio", type = MediaType.AUDIO),
                    media("photo", type = MediaType.PHOTO),
                )
            val service = service(store = store)

            assertEquals(2, service.deleteAllVideos())

            assertEquals(setOf("audio", "photo"), store.items.keys)
        }

    @Test
    fun `recalculate expiry only changes unpinned items`() =
        runTest {
            val pinned = media("pinned", expiresAt = now.plusSeconds(30 * 86_400), pinned = true)
            val store = FakeLibraryStore(media("free", expiresAt = now.plusSeconds(30 * 86_400)), pinned)
            val service = service(store = store)

            assertEquals(1, service.recalculateExpiryForUnpinned(3))

            assertEquals(now.minusSeconds(60).plusSeconds(3 * 86_400), store.items.getValue("free").expiresAt)
            assertEquals(pinned, store.items.getValue("pinned"))
        }

    @Test
    fun `startup sweep removes stale scratch and missing file rows`() =
        runTest {
            val present = media("present", expiresAt = now.plusSeconds(60))
            val missing = media("missing", expiresAt = now.plusSeconds(60))
            val store = FakeLibraryStore(present, missing)
            val files = FakeFileStore(store.items.values).apply { ignore("missing") }
            val service = service(store = store, files = files)

            val report = service.startupSweep(now)

            assertEquals(1, report.orphanScratchDirectories)
            assertEquals(1, report.missingFileRows)
            assertEquals(setOf("present"), store.items.keys)
            assertEquals(now.minusSeconds(2 * 3_600), files.lastScratchCutoff)
        }

    @Test
    fun `maintenance combines ttl, reconciliation, scratch and quota`() =
        runTest {
            val store =
                FakeLibraryStore(
                    media("expired", expiresAt = now.minusSeconds(1), size = 10),
                    media("kept", expiresAt = now.plusSeconds(60), size = 70),
                    media("quota", expiresAt = now.plusSeconds(30), size = 70),
                )
            val files = FakeFileStore(store.items.values)
            val settings = FakeSettings(AppSettings(maxCacheBytes = 100))
            val service = service(store = store, settings = settings, files = files)

            val report = service.runMaintenance(now)

            assertEquals(1, report.expiredItems)
            assertEquals(1, report.quotaEvictions)
            assertEquals(0, report.missingFileRows)
            assertEquals(1, report.orphanScratchDirectories)
            assertEquals(setOf("kept"), store.items.keys)
        }

    @Test
    fun `delete now removes pinned items`() =
        runTest {
            val store = FakeLibraryStore(media("pinned", pinned = true))
            val service = service(store = store)

            assertTrue(service.deleteNow("pinned"))
            assertTrue(store.items.isEmpty())
            assertEquals(false, service.deleteNow("pinned"))
        }

    @Test
    fun `new item expires after the default retention`() =
        runTest {
            val service = service()

            assertEquals(now.plusSeconds(30 * 86_400), service.defaultExpiry())
        }

    private fun service(
        store: FakeLibraryStore = FakeLibraryStore(),
        settings: FakeSettings = FakeSettings(AppSettings()),
        files: FakeFileStore = FakeFileStore(store.items.values),
    ): RetentionService =
        RetentionService(
            library = store,
            settings = settings,
            files = files,
            clock = Clock.fixed(now, ZoneOffset.UTC),
            ioDispatcher = Dispatchers.Unconfined,
        )

    private fun media(
        id: String,
        expiresAt: Instant? = now.plusSeconds(30 * 86_400),
        pinned: Boolean = false,
        size: Long = 10,
        type: MediaType = MediaType.VIDEO,
    ): DownloadedMedia =
        DownloadedMedia(
            id = id,
            sourceUrl = "https://example.com/$id",
            platform = Platform.YOUTUBE,
            title = "title $id",
            mediaType = type,
            filePath = "/library/$id/video.mp4",
            thumbPath = "/library/$id/thumb.jpg",
            sizeBytes = size,
            createdAt = now.minusSeconds(60),
            expiresAt = expiresAt,
            pinned = pinned,
        )

    private class FakeLibraryStore(
        vararg initial: DownloadedMedia,
    ) : MediaLibraryStore {
        val items: MutableMap<String, DownloadedMedia> = initial.associateBy { it.id }.toMutableMap()
        private val state = MutableStateFlow(sorted())

        override fun observeAll(): Flow<List<DownloadedMedia>> = state

        override suspend fun all(): List<DownloadedMedia> = sorted()

        override suspend fun get(id: String): DownloadedMedia? = items[id]

        override suspend fun save(media: DownloadedMedia) {
            items[media.id] = media
            state.value = sorted()
        }

        override suspend fun delete(id: String) {
            items.remove(id)
            state.value = sorted()
        }

        override suspend fun setPinned(
            id: String,
            pinned: Boolean,
        ) {
            items[id]?.let { items[id] = it.copy(pinned = pinned) }
            state.value = sorted()
        }

        override suspend fun markExportedToGallery(id: String) {
            items[id]?.let { items[id] = it.copy(exportedToGallery = true) }
            state.value = sorted()
        }

        override suspend fun markSeen(id: String) {
            items[id]?.let { items[id] = it.copy(seen = true) }
            state.value = sorted()
        }

        override suspend fun deleteExpired(now: Instant): Int {
            val expired = items.values.filter { it.isExpired(now) }
            expired.forEach { items.remove(it.id) }
            state.value = sorted()
            return expired.size
        }

        override suspend fun usedBytes(): Long = items.values.sumOf { it.sizeBytes }

        override suspend fun deleteAll(includePinned: Boolean): Int {
            val removed = items.values.filter { includePinned || !it.pinned }
            removed.forEach { items.remove(it.id) }
            state.value = sorted()
            return removed.size
        }

        private fun sorted(): List<DownloadedMedia> = items.values.sortedByDescending { it.createdAt }
    }

    private class FakeFileStore(
        initialItems: Collection<DownloadedMedia>,
    ) : LibraryFileStore {
        val existing: MutableSet<String> =
            initialItems.flatMap { listOfNotNull(it.filePath, it.thumbPath) }.toMutableSet()
        val deleted: MutableList<String> = mutableListOf()
        val deletedDirectories: MutableList<String> = mutableListOf()
        var lastScratchCutoff: Instant? = null
        var scratchRemovals: Int = 1

        fun ignore(id: String) {
            existing.remove("/library/$id/video.mp4")
        }

        override fun exists(path: String): Boolean = path in existing

        override fun deleteFiles(paths: Collection<String>): Int {
            var count = 0
            paths.forEach { path ->
                if (existing.remove(path)) {
                    deleted.add(path)
                    count++
                }
            }
            return count
        }

        override fun deleteItemDirectory(itemId: String): Boolean {
            deletedDirectories.add(itemId)
            return true
        }

        override fun sweepScratch(olderThan: Instant): Int {
            lastScratchCutoff = olderThan
            return scratchRemovals
        }
    }

    private class FakeSettings(
        initial: AppSettings,
    ) : SettingsRepository {
        private val state = MutableStateFlow(initial)
        override val settings: Flow<AppSettings> = state

        override suspend fun current(): AppSettings = state.value

        override suspend fun update(settings: AppSettings) {
            state.value = settings
        }
    }
}
