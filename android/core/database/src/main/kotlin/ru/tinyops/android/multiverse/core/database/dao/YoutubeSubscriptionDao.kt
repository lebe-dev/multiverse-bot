package ru.tinyops.android.multiverse.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import ru.tinyops.android.multiverse.core.database.entity.SeenVideoEntity
import ru.tinyops.android.multiverse.core.database.entity.YoutubeSubscriptionEntity

@Dao
interface YoutubeSubscriptionDao {
    @Query("SELECT * FROM youtube_subscriptions ORDER BY created_at, channel_id")
    fun observeAll(): Flow<List<YoutubeSubscriptionEntity>>

    @Query("SELECT * FROM youtube_subscriptions ORDER BY created_at, channel_id")
    suspend fun all(): List<YoutubeSubscriptionEntity>

    @Query("SELECT channel_id FROM youtube_subscriptions ORDER BY created_at, channel_id")
    suspend fun channelIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(subscription: YoutubeSubscriptionEntity): Long

    @Query("DELETE FROM youtube_subscriptions WHERE channel_id = :channelId")
    suspend fun delete(channelId: String): Int

    @Query("SELECT EXISTS(SELECT 1 FROM seen_videos WHERE channel_id = :channelId AND video_id = :videoId)")
    suspend fun hasSeen(
        channelId: String,
        videoId: String,
    ): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markSeen(seen: SeenVideoEntity): Long

    @Query("DELETE FROM seen_videos WHERE channel_id = :channelId")
    suspend fun deleteSeenForChannel(channelId: String): Int

    @Query("DELETE FROM seen_videos WHERE seen_at < :threshold")
    suspend fun deleteSeenBefore(threshold: Long): Int
}
