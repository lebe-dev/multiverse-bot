package ru.tinyops.android.multiverse.core.database.store

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ru.tinyops.android.multiverse.core.database.MultiverseDatabase
import ru.tinyops.android.multiverse.core.database.dao.StorySubscriptionDao
import ru.tinyops.android.multiverse.core.database.entity.SeenStoryEntity
import ru.tinyops.android.multiverse.core.database.entity.StorySubscriptionEntity
import ru.tinyops.android.multiverse.core.domain.AlreadySubscribedException
import ru.tinyops.android.multiverse.core.domain.NotSubscribedException
import ru.tinyops.android.multiverse.core.domain.StorySubscription
import ru.tinyops.android.multiverse.core.domain.StorySubscriptionStore
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomStorySubscriptionStore
    @Inject
    constructor(
        private val database: MultiverseDatabase,
        private val dao: StorySubscriptionDao,
    ) : StorySubscriptionStore {
        override fun observeSubscriptions(): Flow<List<StorySubscription>> =
            dao.observeAll().map { rows -> rows.map { it.toDomain() } }

        override suspend fun subscriptions(): List<StorySubscription> = dao.all().map { it.toDomain() }

        override suspend fun usernames(): List<String> = dao.usernames()

        override suspend fun addSubscription(username: String) {
            val inserted =
                dao.insert(
                    StorySubscriptionEntity(
                        username = username,
                        createdAt = Instant.now().toEpochMilli(),
                    ),
                )
            if (inserted == -1L) {
                throw AlreadySubscribedException()
            }
        }

        override suspend fun removeSubscription(username: String) {
            database.withTransaction {
                if (dao.delete(username) == 0) {
                    throw NotSubscribedException()
                }
                dao.deleteSeenForUser(username)
            }
        }

        override suspend fun hasSeenStory(
            username: String,
            storyId: String,
        ): Boolean = dao.hasSeen(username, storyId)

        override suspend fun markStorySeen(
            username: String,
            storyId: String,
        ) {
            dao.markSeen(
                SeenStoryEntity(
                    username = username,
                    storyId = storyId,
                    seenAt = Instant.now().toEpochMilli(),
                ),
            )
        }

        override suspend fun cleanupSeen(olderThan: Instant): Int = dao.deleteSeenBefore(olderThan.toEpochMilli())
    }
