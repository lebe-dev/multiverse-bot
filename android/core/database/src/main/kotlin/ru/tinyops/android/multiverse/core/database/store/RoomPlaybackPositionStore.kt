package ru.tinyops.android.multiverse.core.database.store

import ru.tinyops.android.multiverse.core.database.dao.PlaybackPositionDao
import ru.tinyops.android.multiverse.core.database.entity.PlaybackPositionEntity
import ru.tinyops.android.multiverse.core.domain.PlaybackPositionStore
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomPlaybackPositionStore
    @Inject
    constructor(
        private val dao: PlaybackPositionDao,
    ) : PlaybackPositionStore {
        override suspend fun position(mediaId: String): Long? = dao.position(mediaId)

        override suspend fun save(
            mediaId: String,
            positionMs: Long,
            updatedAt: Instant,
        ) {
            dao.upsert(
                PlaybackPositionEntity(
                    mediaId = mediaId,
                    positionMs = positionMs,
                    updatedAt = updatedAt.toEpochMilli(),
                ),
            )
        }

        override suspend fun clear(mediaId: String) {
            dao.delete(mediaId)
        }
    }
