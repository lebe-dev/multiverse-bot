package ru.tinyops.android.multiverse.core.database.store

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ru.tinyops.android.multiverse.core.database.dao.DownloadJobDao
import ru.tinyops.android.multiverse.core.domain.DownloadJob
import ru.tinyops.android.multiverse.core.domain.DownloadJobStore
import ru.tinyops.android.multiverse.core.domain.DownloadStatus
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomDownloadJobStore
    @Inject
    constructor(
        private val dao: DownloadJobDao,
    ) : DownloadJobStore {
        override fun observeActive(): Flow<List<DownloadJob>> =
            dao.observeActive().map { rows -> rows.map { it.toDomain() } }

        override fun observeAll(): Flow<List<DownloadJob>> = dao.observeAll().map { rows -> rows.map { it.toDomain() } }

        override suspend fun active(): List<DownloadJob> = dao.active().map { it.toDomain() }

        override suspend fun save(job: DownloadJob) {
            dao.upsert(job.toEntity())
        }

        override suspend fun updateProgress(
            id: String,
            progress: Int,
            status: DownloadStatus,
        ) {
            dao.updateProgress(
                id = id,
                progress = progress,
                status = status.name,
                updatedAt = Instant.now().toEpochMilli(),
            )
        }

        override suspend fun delete(id: String) {
            dao.delete(id)
        }

        override suspend fun deleteCompleted(): Int = dao.deleteCompleted()
    }
