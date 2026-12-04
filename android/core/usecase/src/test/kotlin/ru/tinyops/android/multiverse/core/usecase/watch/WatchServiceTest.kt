package ru.tinyops.android.multiverse.core.usecase.watch

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.tinyops.android.multiverse.core.domain.AlreadySubscribedException
import ru.tinyops.android.multiverse.core.domain.FeedVideo
import ru.tinyops.android.multiverse.core.domain.NotSubscribedException
import java.time.Duration
import java.time.Instant
import kotlin.test.assertFailsWith

class WatchServiceTest {
    private val store = FakeSubscriptionStore()
    private val notifier = RecordingNotifier()

    @Test
    fun `subscribe stores the channel and seeds the feed`() =
        runTest {
            val service = service(feed = listOf(video("v1")))

            service.subscribe("UC123")

            assertEquals(listOf("UC123"), store.channelIds())
            assertTrue(store.hasSeenVideo("UC123", "v1"))
            assertTrue(notifier.videos.isEmpty())
        }

    @Test
    fun `subscribe tolerates a failing seed feed`() =
        runTest {
            val service = service(feedError = IllegalStateException("network"))

            service.subscribe("UC123")

            assertEquals(listOf("UC123"), store.channelIds())
        }

    @Test
    fun `duplicate subscribe is rejected by the store`() =
        runTest {
            val service = service()
            service.subscribe("UC123")

            assertFailsWith<AlreadySubscribedException> { service.subscribe("UC123") }
        }

    @Test
    fun `subscription limit is enforced`() =
        runTest {
            val first = service(limits = WatchLimits(maxSubscriptions = 1), channelId = "UC123")
            first.subscribe("UC123")

            assertFailsWith<WatchError.MaxSubscriptions> {
                service(limits = WatchLimits(maxSubscriptions = 1), channelId = "UC456").subscribe("UC456")
            }
        }

    @Test
    fun `duplicate subscribe at limit throws already subscribed`() =
        runTest {
            val service = service(limits = WatchLimits(maxSubscriptions = 1))
            service.subscribe("UC123")

            assertFailsWith<AlreadySubscribedException> { service.subscribe("UC123") }
        }

    @Test
    fun `outer timeout cancellation propagates out of poll`() =
        runTest {
            store.addSubscription("UC123", "Channel")
            val slowFetcher =
                YoutubeFeedFetcher {
                    delay(5_000)
                    emptyList()
                }
            val service =
                WatchService(
                    store = store,
                    fetcher = slowFetcher,
                    resolver = YoutubeChannelResolver { ResolvedChannel("UC123", "Channel") },
                    notifier = notifier,
                    clock = FixedClock.clock,
                )

            assertFailsWith<TimeoutCancellationException> {
                withTimeout(50) { service.poll() }
            }
        }

    @Test
    fun `global channel limit is enforced for new channels`() =
        runTest {
            val first = service(limits = WatchLimits(maxSubscriptions = 10, maxChannels = 1))
            first.subscribe("UC123")

            assertFailsWith<WatchError.MaxChannels> {
                service(
                    limits = WatchLimits(maxSubscriptions = 10, maxChannels = 1),
                    channelId = "UC456",
                ).subscribe("UC456")
            }
        }

    @Test
    fun `resolver failure is surfaced`() =
        runTest {
            val service = service(resolverError = WatchError.ChannelNotFound())

            assertFailsWith<WatchError.ChannelNotFound> { service.subscribe("bad") }
        }

    @Test
    fun `unsubscribe removes the channel`() =
        runTest {
            val service = service()
            service.subscribe("UC123")

            service.unsubscribe("UC123")

            assertTrue(store.channelIds().isEmpty())
        }

    @Test
    fun `unsubscribe of an unknown channel fails`() =
        runTest {
            assertFailsWith<NotSubscribedException> { service().unsubscribe("UC123") }
        }

    @Test
    fun `poll notifies a new fresh video and marks it seen`() =
        runTest {
            val service = service(feed = listOf(video("newvid", FixedClock.instant.minus(Duration.ofHours(1)))))
            service.subscribe("UC123")
            store.markVideoSeen("UC123", "newvid")

            service.poll()

            assertTrue(notifier.videos.isEmpty())

            val second = service(feed = listOf(video("newer", FixedClock.instant.minus(Duration.ofMinutes(5)))))
            second.poll()

            assertEquals(listOf("newer"), notifier.videos.map { it.videoId })
            assertTrue(store.hasSeenVideo("UC123", "newer"))
        }

    @Test
    fun `poll skips an already seen video`() =
        runTest {
            val service = service(feed = listOf(video("oldvid")))
            service.subscribe("UC123")

            service.poll()

            assertTrue(notifier.videos.isEmpty())
        }

    @Test
    fun `one failing channel does not abort the cycle`() =
        runTest {
            store.addSubscription("UC123", "Failing")
            store.addSubscription("UC456", "Working")
            val fetcher =
                YoutubeFeedFetcher { channelId ->
                    if (channelId == "UC123") error("network")
                    listOf(video("v1", FixedClock.instant.minus(Duration.ofMinutes(1)), channelId = "UC456"))
                }
            val service =
                WatchService(store, fetcher, FixedChannelResolver("UC123", "C"), notifier, clock = FixedClock.clock)

            service.poll()

            assertEquals(listOf("v1"), notifier.videos.map { it.videoId })
        }

    @Test
    fun `stale and timestamp-less videos are not notified`() =
        runTest {
            store.addSubscription("UC123", "Channel")
            val fetcher =
                YoutubeFeedFetcher {
                    listOf(
                        video("old", FixedClock.instant.minus(Duration.ofHours(72))),
                        video("unknown", Instant.EPOCH),
                        video("fresh", FixedClock.instant.minus(Duration.ofHours(1))),
                    )
                }
            val service =
                WatchService(store, fetcher, FixedChannelResolver("UC123", "C"), notifier, clock = FixedClock.clock)

            service.poll()

            assertEquals(listOf("fresh"), notifier.videos.map { it.videoId })
        }

    @Test
    fun `failed notification leaves the video unseen`() =
        runTest {
            store.addSubscription("UC123", "Channel")
            notifier.fail = true
            val service = service(feed = listOf(video("v1", FixedClock.instant.minus(Duration.ofMinutes(1)))))

            service.poll()

            assertTrue(!store.hasSeenVideo("UC123", "v1"))
        }

    @Test
    fun `poll cleans seen videos older than thirty days`() =
        runTest {
            val service = service()
            service.poll()

            assertEquals(
                FixedClock.instant.minus(Duration.ofDays(30)),
                store.lastCleanupCutoff,
            )
        }

    private fun service(
        feed: List<FeedVideo> = emptyList(),
        feedError: Throwable? = null,
        limits: WatchLimits = WatchLimits(),
        resolverError: Throwable? = null,
        channelId: String = "UC123",
    ): WatchService {
        val fetcher =
            YoutubeFeedFetcher {
                feedError?.let { throw it }
                feed
            }
        val resolver = FixedChannelResolver(channelId, "Test Channel", resolverError)
        return WatchService(store, fetcher, resolver, notifier, limits, FixedClock.clock)
    }

    private fun video(
        id: String,
        published: Instant = FixedClock.instant.minus(Duration.ofHours(1)),
        channelId: String = "UC123",
    ): FeedVideo =
        FeedVideo(
            videoId = id,
            channelId = channelId,
            channelName = "Channel",
            title = "Video $id",
            url = "https://www.youtube.com/watch?v=$id",
            publishedAt = published,
        )
}
