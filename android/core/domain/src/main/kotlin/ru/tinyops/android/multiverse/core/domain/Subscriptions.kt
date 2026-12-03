package ru.tinyops.android.multiverse.core.domain

import kotlinx.coroutines.flow.Flow
import java.time.Instant

/** A YouTube channel the user follows. */
data class YoutubeSubscription(
    val channelId: String,
    val channelName: String,
    val createdAt: Instant,
)

/** A video discovered in a YouTube channel feed. */
data class FeedVideo(
    val videoId: String,
    val channelId: String,
    val channelName: String,
    val title: String,
    val url: String,
    val publishedAt: Instant,
)

/** Persists YouTube subscriptions and seen video state. */
interface SubscriptionStore {
    fun observeSubscriptions(): Flow<List<YoutubeSubscription>>

    suspend fun subscriptions(): List<YoutubeSubscription>

    suspend fun channelIds(): List<String>

    suspend fun addSubscription(
        channelId: String,
        channelName: String,
    )

    suspend fun removeSubscription(channelId: String)

    suspend fun hasSeenVideo(
        channelId: String,
        videoId: String,
    ): Boolean

    suspend fun markVideoSeen(
        channelId: String,
        videoId: String,
    )

    /** Removes seen markers older than [olderThan] and returns the removed count. */
    suspend fun cleanupSeen(olderThan: Instant): Int
}

/** Thrown when a subscription already exists. */
class AlreadySubscribedException : Exception("already subscribed")

/** Thrown when a subscription does not exist. */
class NotSubscribedException : Exception("not subscribed")
