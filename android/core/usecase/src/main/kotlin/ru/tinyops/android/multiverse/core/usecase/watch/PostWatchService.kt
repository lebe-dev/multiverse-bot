@file:Suppress("SwallowedException")

package ru.tinyops.android.multiverse.core.usecase.watch

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withTimeout
import ru.tinyops.android.multiverse.core.domain.PostFetcher
import ru.tinyops.android.multiverse.core.domain.PostItem
import ru.tinyops.android.multiverse.core.domain.PostSubscription
import ru.tinyops.android.multiverse.core.domain.PostSubscriptionStore
import ru.tinyops.android.multiverse.core.domain.StoryResolver
import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * Instagram post subscription watch cycle.
 *
 * Subscribe seeds the current posts as seen. Posts without a timestamp or older than
 * [MAX_POST_AGE] never trigger a notification, even when unseen.
 */
class PostWatchService(
    private val store: PostSubscriptionStore,
    private val fetcher: PostFetcher,
    private val resolver: StoryResolver,
    private val notifier: WatchNotifier,
    private val limits: WatchLimits = WatchLimits(),
    private val clock: Clock = Clock.systemUTC(),
    private val pollJitter: Duration = Duration.ZERO,
) {
    fun subscriptions(): Flow<List<PostSubscription>> = store.observeSubscriptions()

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
        val posts = fetch(username) ?: return
        for (post in posts) {
            try {
                store.markPostSeen(username, post.postId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ignored: Exception) {
                // Seeding is best effort.
            }
        }
    }

    private suspend fun pollUsername(username: String) {
        val posts = fetch(username) ?: return
        val now = clock.instant()
        for (post in posts) {
            if (!isFresh(post, now)) continue
            notifyIfUnseen(username, post)
        }
    }

    private suspend fun notifyIfUnseen(
        username: String,
        post: PostItem,
    ) {
        val seen = seenSafely(username, post.postId) ?: return
        if (seen) return

        if (!notifySafely(post)) return
        markSeenSafely(username, post.postId)
    }

    private fun isFresh(
        post: PostItem,
        now: Instant,
    ): Boolean =
        post.timestamp != Instant.EPOCH &&
            Duration.between(post.timestamp, now) <= MAX_POST_AGE

    private suspend fun seenSafely(
        username: String,
        postId: String,
    ): Boolean? =
        try {
            store.hasSeenPost(username, postId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ignored: Exception) {
            null
        }

    private suspend fun notifySafely(post: PostItem): Boolean =
        try {
            notifier.notifyNewPost(post)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ignored: Exception) {
            false
        }

    private suspend fun markSeenSafely(
        username: String,
        postId: String,
    ) {
        try {
            store.markPostSeen(username, postId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ignored: Exception) {
            // Prefer a duplicate notification later over a missed post.
        }
    }

    private suspend fun fetch(username: String): List<PostItem>? =
        try {
            withTimeout(FETCH_TIMEOUT_MS) { fetcher.fetchPosts(username) }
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
        /** Posts older than this are never announced, even when unseen. */
        val MAX_POST_AGE: Duration = Duration.ofHours(48)

        internal val SEEN_RETENTION: Duration = Duration.ofDays(30)

        private const val FETCH_TIMEOUT_MS = 60_000L
    }
}
