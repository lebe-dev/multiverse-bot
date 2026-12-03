package ru.tinyops.android.multiverse.core.database.store

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ru.tinyops.android.multiverse.core.database.MultiverseDatabase
import ru.tinyops.android.multiverse.core.database.dao.YoutubeSubscriptionDao
import ru.tinyops.android.multiverse.core.database.entity.SeenVideoEntity
import ru.tinyops.android.multiverse.core.database.entity.YoutubeSubscriptionEntity
import ru.tinyops.android.multiverse.core.domain.AlreadySubscribedException
import ru.tinyops.android.multiverse.core.domain.NotSubscribedException
import ru.tinyops.android.multiverse.core.domain.SubscriptionStore
import ru.tinyops.android.multiverse.core.domain.YoutubeSubscription
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomSubscriptionStore
    @Inject
    constructor(
        private val database: MultiverseDatabase,
        private val dao: YoutubeSubscriptionDao,
    ) : SubscriptionStore {
        override fun observeSubscriptions(): Flow<List<YoutubeSubscription>> =
            dao.observeAll().map { rows -> rows.map { it.toDomain() } }

        override suspend fun subscriptions(): List<YoutubeSubscription> = dao.all().map { it.toDomain() }

        override suspend fun channelIds(): List<String> = dao.channelIds()

        override suspend fun addSubscription(
            channelId: String,
            channelName: String,
        ) {
            val inserted =
                dao.insert(
                    YoutubeSubscriptionEntity(
                        channelId = channelId,
                        channelName = channelName,
                        createdAt = Instant.now().toEpochMilli(),
                    ),
                )
            if (inserted == -1L) {
                throw AlreadySubscribedException()
            }
        }

        override suspend fun removeSubscription(channelId: String) {
            database.withTransaction {
                if (dao.delete(channelId) == 0) {
                    throw NotSubscribedException()
                }
                dao.deleteSeenForChannel(channelId)
            }
        }

        override suspend fun hasSeenVideo(
            channelId: String,
            videoId: String,
        ): Boolean = dao.hasSeen(channelId, videoId)

        override suspend fun markVideoSeen(
            channelId: String,
            videoId: String,
        ) {
            dao.markSeen(
                SeenVideoEntity(
                    channelId = channelId,
                    videoId = videoId,
                    seenAt = Instant.now().toEpochMilli(),
                ),
            )
        }

        override suspend fun cleanupSeen(olderThan: Instant): Int = dao.deleteSeenBefore(olderThan.toEpochMilli())
    }
