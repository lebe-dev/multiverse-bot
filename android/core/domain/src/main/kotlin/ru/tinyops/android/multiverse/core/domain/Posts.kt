package ru.tinyops.android.multiverse.core.domain

import kotlinx.coroutines.flow.Flow
import java.time.Instant

/** An Instagram account whose posts the user follows. */
data class PostSubscription(
    val username: String,
    val createdAt: Instant,
)

/** A single post discovered during a poll. */
data class PostItem(
    val postId: String,
    val username: String,
    val title: String,
    val url: String,
    val timestamp: Instant,
)

/** Persists Instagram post subscriptions and seen state. */
interface PostSubscriptionStore {
    fun observeSubscriptions(): Flow<List<PostSubscription>>

    suspend fun subscriptions(): List<PostSubscription>

    suspend fun usernames(): List<String>

    suspend fun addSubscription(username: String)

    suspend fun removeSubscription(username: String)

    suspend fun hasSeenPost(
        username: String,
        postId: String,
    ): Boolean

    suspend fun markPostSeen(
        username: String,
        postId: String,
    )

    /** Removes seen markers older than [olderThan] and returns the removed count. */
    suspend fun cleanupSeen(olderThan: Instant): Int
}

/** Lists recent posts of an Instagram account. */
interface PostFetcher {
    suspend fun fetchPosts(username: String): List<PostItem>
}
