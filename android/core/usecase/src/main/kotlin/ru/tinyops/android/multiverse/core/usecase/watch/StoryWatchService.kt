@file:Suppress("SwallowedException")

package ru.tinyops.android.multiverse.core.usecase.watch

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withTimeout
import ru.tinyops.android.multiverse.core.domain.StoryFetcher
import ru.tinyops.android.multiverse.core.domain.StoryItem
import ru.tinyops.android.multiverse.core.domain.StoryResolver
import ru.tinyops.android.multiverse.core.domain.StorySubscription
import ru.tinyops.android.multiverse.core.domain.StorySubscriptionStore
import java.time.Clock
import java.time.Duration

/**
 * Instagram story subscription watch cycle.
 *
 * Subscribe seeds the current stories as seen. A poll visits every username; a failure for one
 * username never aborts the others.
 */
class StoryWatchService(
    private val store: StorySubscriptionStore,
    private val fetcher: StoryFetcher,
    private val resolver: StoryResolver,
    private val notifier: WatchNotifier,
    private val limits: WatchLimits = WatchLimits(),
    private val clock: Clock = Clock.systemUTC(),
    private val pollJitter: Duration = Duration.ZERO,
) {
    fun subscriptions(): Flow<List<StorySubscription>> = store.observeSubscriptions()

    suspend fun subscribe(input: String) {
        val username = resolver.resolve(input)
        if (store.subscriptions().size >= limits.maxSubscriptions) throw WatchError.MaxSubscriptions()
        val existing = store.usernames()
        if (username !in existing && existing.size >= limits.maxChannels) throw WatchError.MaxChannels()

        store.addSubscription(username)
        seed(username)
    }

    suspend fun unsubscribe(username: String) = store.removeSubscription(username)

    suspend fun poll() {
        val usernames = store.usernames()
        usernames.forEachIndexed { index, username ->
            currentCoroutineContext().ensureActive()
            if (index > 0 && !pollJitter.isZero) delay(pollJitter.toMillis())
            pollUsername(username)
        }
        cleanupSeen()
    }

    private suspend fun seed(username: String) {
        val stories = fetch(username) ?: return
        for (story in stories) {
            try {
                store.markStorySeen(username, story.storyId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ignored: Exception) {
                // Seeding is best effort.
            }
        }
    }

    private suspend fun pollUsername(username: String) {
        val stories = fetch(username) ?: return
        for (story in stories) {
            notifyIfUnseen(username, story)
        }
    }

    private suspend fun notifyIfUnseen(
        username: String,
        story: StoryItem,
    ) {
        val seen = seenSafely(username, story.storyId) ?: return
        if (seen) return

        if (!notifySafely(story)) return
        markSeenSafely(username, story.storyId)
    }

    private suspend fun seenSafely(
        username: String,
        storyId: String,
    ): Boolean? =
        try {
            store.hasSeenStory(username, storyId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ignored: Exception) {
            null
        }

    private suspend fun notifySafely(story: StoryItem): Boolean =
        try {
            notifier.notifyNewStory(story)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ignored: Exception) {
            false
        }

    private suspend fun markSeenSafely(
        username: String,
        storyId: String,
    ) {
        try {
            store.markStorySeen(username, storyId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ignored: Exception) {
            // Prefer a duplicate notification later over a missed story.
        }
    }

    private suspend fun fetch(username: String): List<StoryItem>? =
        try {
            withTimeout(FETCH_TIMEOUT_MS) { fetcher.fetchStoryIds(username) }
        } catch (timeout: TimeoutCancellationException) {
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ignored: Exception) {
            null
        }

    private suspend fun cleanupSeen() {
        try {
            store.cleanupSeen(clock.instant().minus(SEEN_RETENTION))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ignored: Exception) {
            // Seen cleanup is housekeeping only.
        }
    }

    companion object {
        internal val SEEN_RETENTION: Duration = Duration.ofDays(3)

        private const val FETCH_TIMEOUT_MS = 60_000L
    }
}
