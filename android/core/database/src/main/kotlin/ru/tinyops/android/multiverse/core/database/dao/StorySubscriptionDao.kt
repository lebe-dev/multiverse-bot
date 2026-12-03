package ru.tinyops.android.multiverse.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import ru.tinyops.android.multiverse.core.database.entity.SeenStoryEntity
import ru.tinyops.android.multiverse.core.database.entity.StorySubscriptionEntity

@Dao
interface StorySubscriptionDao {
    @Query("SELECT * FROM instagram_story_subscriptions ORDER BY created_at, username")
    fun observeAll(): Flow<List<StorySubscriptionEntity>>

    @Query("SELECT * FROM instagram_story_subscriptions ORDER BY created_at, username")
    suspend fun all(): List<StorySubscriptionEntity>

    @Query("SELECT username FROM instagram_story_subscriptions ORDER BY created_at, username")
    suspend fun usernames(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(subscription: StorySubscriptionEntity): Long

    @Query("DELETE FROM instagram_story_subscriptions WHERE username = :username")
    suspend fun delete(username: String): Int

    @Query("SELECT EXISTS(SELECT 1 FROM seen_stories WHERE username = :username AND story_id = :storyId)")
    suspend fun hasSeen(
        username: String,
        storyId: String,
    ): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markSeen(seen: SeenStoryEntity): Long

    @Query("DELETE FROM seen_stories WHERE username = :username")
    suspend fun deleteSeenForUser(username: String): Int

    @Query("DELETE FROM seen_stories WHERE seen_at < :threshold")
    suspend fun deleteSeenBefore(threshold: Long): Int
}
