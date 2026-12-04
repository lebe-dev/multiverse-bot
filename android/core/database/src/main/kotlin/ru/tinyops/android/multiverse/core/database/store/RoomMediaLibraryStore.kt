package ru.tinyops.android.multiverse.core.database.store

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ru.tinyops.android.multiverse.core.database.dao.MediaLibraryDao
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.MediaLibraryStore
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomMediaLibraryStore
    @Inject
    constructor(
        private val dao: MediaLibraryDao,
    ) : MediaLibraryStore {
        override fun observeAll(): Flow<List<DownloadedMedia>> =
            dao.observeAll().map { rows -> rows.map { it.toDomain() } }

        override suspend fun all(): List<DownloadedMedia> = dao.all().map { it.toDomain() }

        override suspend fun get(id: String): DownloadedMedia? = dao.get(id)?.toDomain()

        override suspend fun save(media: DownloadedMedia) {
            dao.upsert(media.toEntity())
        }

        override suspend fun delete(id: String) {
            dao.delete(id)
        }

        override suspend fun setPinned(
            id: String,
            pinned: Boolean,
        ) {
            dao.setPinned(id, pinned)
        }

        override suspend fun markExportedToGallery(id: String) {
            dao.markExportedToGallery(id)
        }

        override suspend fun markSeen(id: String) {
            dao.markSeen(id)
        }

        override suspend fun deleteExpired(now: Instant): Int = dao.deleteExpired(now.toEpochMilli())

        override suspend fun usedBytes(): Long = dao.usedBytes()

        override suspend fun deleteAll(includePinned: Boolean): Int =
            if (includePinned) dao.deleteAll() else dao.deleteAllUnpinned()
    }
