@file:Suppress("SwallowedException")

package ru.tinyops.android.multiverse.core.usecase.watch

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withTimeout
import ru.tinyops.android.multiverse.core.domain.FeedVideo
import ru.tinyops.android.multiverse.core.domain.SubscriptionStore
import ru.tinyops.android.multiverse.core.domain.YoutubeSubscription
import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * YouTube subscription watch cycle.
 *
 * Subscribe validates the channel, stores it, and seeds the current feed as seen so the first
 * poll does not announce the backlog. A poll visits every channel; a failure for one channel
 * never aborts the others.
 */
class WatchService(
    private val store: SubscriptionStore,
    private val fetcher: YoutubeFeedFetcher,
    private val resolver: YoutubeChannelResolver,
    private val notifier: WatchNotifier,
    private val limits: WatchLimits = WatchLimits(),
    private val clock: Clock = Clock.systemUTC(),
) {
    fun subscriptions(): Flow<List<YoutubeSubscription>> = store.observeSubscriptions()

    suspend fun subscribe(input: String) {
        val channel = resolver.resolve(input)
        if (store.subscriptions().size >= limits.maxSubscriptions) throw WatchError.MaxSubscriptions()
        val existing = store.channelIds()
        if (channel.channelId !in existing && existing.size >= limits.maxChannels) throw WatchError.MaxChannels()

        store.addSubscription(channel.channelId, channel.channelName)
        seed(channel.channelId)
    }

    suspend fun unsubscribe(channelId: String) = store.removeSubscription(channelId)

    suspend fun poll() {
        for (channelId in store.channelIds()) {
            currentCoroutineContext().ensureActive()
            pollChannel(channelId)
        }
        cleanupSeen()
    }

    private suspend fun seed(channelId: String) {
        val videos = fetch(channelId) ?: return
        for (video in videos) {
            try {
                store.markVideoSeen(channelId, video.videoId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ignored: Exception) {
                // Seeding is best effort; a missing marker only risks one extra notification.
            }
        }
    }

    private suspend fun pollChannel(channelId: String) {
        val videos = fetch(channelId) ?: return
        val now = clock.instant()
        for (video in videos) {
            if (!isFresh(video, now)) continue
            notifyIfUnseen(channelId, video)
        }
    }

    private suspend fun notifyIfUnseen(
        channelId: String,
        video: FeedVideo,
    ) {
        val seen = seenSafely(channelId, video.videoId) ?: return
        if (seen) return

        if (!notifySafely(video)) return
        markSeenSafely(channelId, video.videoId)
    }

    private fun isFresh(
        video: FeedVideo,
        now: Instant,
    ): Boolean =
        video.publishedAt != Instant.EPOCH &&
            Duration.between(video.publishedAt, now) <= MAX_VIDEO_AGE

    private suspend fun seenSafely(
        channelId: String,
        videoId: String,
    ): Boolean? =
        try {
            store.hasSeenVideo(channelId, videoId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ignored: Exception) {
            null
        }

    private suspend fun notifySafely(video: FeedVideo): Boolean =
        try {
            notifier.notifyNewVideo(video)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ignored: Exception) {
            false
        }

    private suspend fun markSeenSafely(
        channelId: String,
        videoId: String,
    ) {
        try {
            store.markVideoSeen(channelId, videoId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ignored: Exception) {
            // Prefer a duplicate notification later over a missed video.
        }
    }

    private suspend fun fetch(channelId: String): List<FeedVideo>? =
        try {
            withTimeout(FETCH_TIMEOUT_MS) { fetcher.fetchFeed(channelId) }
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
        /** Videos older than this are never announced, even when unseen. */
        val MAX_VIDEO_AGE: Duration = Duration.ofHours(48)

        internal val SEEN_RETENTION: Duration = Duration.ofDays(30)

        private const val FETCH_TIMEOUT_MS = 15_000L
    }
}
