package ru.tinyops.android.multiverse.core.database.store

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ru.tinyops.android.multiverse.core.database.MultiverseDatabase
import ru.tinyops.android.multiverse.core.database.dao.PostSubscriptionDao
import ru.tinyops.android.multiverse.core.database.entity.PostSubscriptionEntity
import ru.tinyops.android.multiverse.core.database.entity.SeenPostEntity
import ru.tinyops.android.multiverse.core.domain.AlreadySubscribedException
import ru.tinyops.android.multiverse.core.domain.NotSubscribedException
import ru.tinyops.android.multiverse.core.domain.PostSubscription
import ru.tinyops.android.multiverse.core.domain.PostSubscriptionStore
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomPostSubscriptionStore
    @Inject
    constructor(
        private val database: MultiverseDatabase,
        private val dao: PostSubscriptionDao,
    ) : PostSubscriptionStore {
        override fun observeSubscriptions(): Flow<List<PostSubscription>> =
            dao.observeAll().map { rows -> rows.map { it.toDomain() } }

        override suspend fun subscriptions(): List<PostSubscription> = dao.all().map { it.toDomain() }

        override suspend fun usernames(): List<String> = dao.usernames()

        override suspend fun addSubscription(username: String) {
            val inserted =
                dao.insert(
                    PostSubscriptionEntity(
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

        override suspend fun hasSeenPost(
            username: String,
            postId: String,
        ): Boolean = dao.hasSeen(username, postId)

        override suspend fun markPostSeen(
            username: String,
            postId: String,
        ) {
            dao.markSeen(
                SeenPostEntity(
                    username = username,
                    postId = postId,
                    seenAt = Instant.now().toEpochMilli(),
                ),
            )
        }

        override suspend fun cleanupSeen(olderThan: Instant): Int = dao.deleteSeenBefore(olderThan.toEpochMilli())
    }
