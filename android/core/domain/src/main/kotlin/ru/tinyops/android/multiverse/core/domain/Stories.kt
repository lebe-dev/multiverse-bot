package ru.tinyops.android.multiverse.core.domain

import kotlinx.coroutines.flow.Flow
import java.time.Instant

/** An Instagram account whose stories the user follows. */
data class StorySubscription(
    val username: String,
    val createdAt: Instant,
)

/** A single story discovered during a poll. */
data class StoryItem(
    val storyId: String,
    val username: String,
    val timestamp: Instant,
)

/** Information about the original story when a story is a reshare. */
data class StoryReshare(
    val username: String,
    val storyId: String = "",
)

/** A downloaded story file ready for delivery. */
data class StoryMedia(
    val storyId: String,
    val username: String,
    val filePath: String,
    val type: MediaType,
    val size: Long,
    val reshare: StoryReshare? = null,
)

/** Persists Instagram story subscriptions and seen state. */
interface StorySubscriptionStore {
    fun observeSubscriptions(): Flow<List<StorySubscription>>

    suspend fun subscriptions(): List<StorySubscription>

    suspend fun usernames(): List<String>

    suspend fun addSubscription(username: String)

    suspend fun removeSubscription(username: String)

    suspend fun hasSeenStory(
        username: String,
        storyId: String,
    ): Boolean

    suspend fun markStorySeen(
        username: String,
        storyId: String,
    )

    /** Removes seen markers older than [olderThan] and returns the removed count. */
    suspend fun cleanupSeen(olderThan: Instant): Int
}

/** Lists story ids and downloads individual stories of an account. */
interface StoryFetcher {
    suspend fun fetchStoryIds(username: String): List<StoryItem>

    suspend fun downloadStory(
        username: String,
        storyId: String,
    ): StoryMedia
}

/** Validates and normalizes an Instagram profile URL or username. */
interface StoryResolver {
    suspend fun resolve(input: String): String
}

/** Adds optional metadata to a story. Failures are tolerated by callers. */
interface StoryMetadataEnricher {
    suspend fun enrich(
        username: String,
        storyId: String,
    ): StoryReshare?
}
