package ru.tinyops.android.multiverse.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import ru.tinyops.android.multiverse.core.database.entity.PostSubscriptionEntity
import ru.tinyops.android.multiverse.core.database.entity.SeenPostEntity

@Dao
interface PostSubscriptionDao {
    @Query("SELECT * FROM instagram_post_subscriptions ORDER BY created_at, username")
    fun observeAll(): Flow<List<PostSubscriptionEntity>>

    @Query("SELECT * FROM instagram_post_subscriptions ORDER BY created_at, username")
    suspend fun all(): List<PostSubscriptionEntity>

    @Query("SELECT username FROM instagram_post_subscriptions ORDER BY created_at, username")
    suspend fun usernames(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(subscription: PostSubscriptionEntity): Long

    @Query("DELETE FROM instagram_post_subscriptions WHERE username = :username")
    suspend fun delete(username: String): Int

    @Query("SELECT EXISTS(SELECT 1 FROM seen_posts WHERE username = :username AND post_id = :postId)")
    suspend fun hasSeen(
        username: String,
        postId: String,
    ): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markSeen(seen: SeenPostEntity): Long

    @Query("DELETE FROM seen_posts WHERE username = :username")
    suspend fun deleteSeenForUser(username: String): Int

    @Query("DELETE FROM seen_posts WHERE seen_at < :threshold")
    suspend fun deleteSeenBefore(threshold: Long): Int
}
