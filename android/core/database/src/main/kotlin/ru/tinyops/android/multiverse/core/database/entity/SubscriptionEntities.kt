package ru.tinyops.android.multiverse.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** A followed YouTube channel. */
@Entity(tableName = "youtube_subscriptions")
data class YoutubeSubscriptionEntity(
    @PrimaryKey
    @ColumnInfo(name = "channel_id")
    val channelId: String,
    @ColumnInfo(name = "channel_name")
    val channelName: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)

/** Marker for a YouTube video that was already delivered. */
@Entity(tableName = "seen_videos", primaryKeys = ["channel_id", "video_id"])
data class SeenVideoEntity(
    @ColumnInfo(name = "channel_id")
    val channelId: String,
    @ColumnInfo(name = "video_id")
    val videoId: String,
    @ColumnInfo(name = "seen_at")
    val seenAt: Long,
)

/** A followed Instagram account for stories. */
@Entity(tableName = "instagram_story_subscriptions")
data class StorySubscriptionEntity(
    @PrimaryKey
    @ColumnInfo(name = "username")
    val username: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)

/** Marker for an Instagram story that was already delivered. */
@Entity(tableName = "seen_stories", primaryKeys = ["username", "story_id"])
data class SeenStoryEntity(
    @ColumnInfo(name = "username")
    val username: String,
    @ColumnInfo(name = "story_id")
    val storyId: String,
    @ColumnInfo(name = "seen_at")
    val seenAt: Long,
)

/** A followed Instagram account for posts. */
@Entity(tableName = "instagram_post_subscriptions")
data class PostSubscriptionEntity(
    @PrimaryKey
    @ColumnInfo(name = "username")
    val username: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)

/** Marker for an Instagram post that was already delivered. */
@Entity(tableName = "seen_posts", primaryKeys = ["username", "post_id"])
data class SeenPostEntity(
    @ColumnInfo(name = "username")
    val username: String,
    @ColumnInfo(name = "post_id")
    val postId: String,
    @ColumnInfo(name = "seen_at")
    val seenAt: Long,
)
