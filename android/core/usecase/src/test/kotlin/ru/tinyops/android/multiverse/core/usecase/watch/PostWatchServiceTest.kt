package ru.tinyops.android.multiverse.core.usecase.watch

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.tinyops.android.multiverse.core.domain.AlreadySubscribedException
import ru.tinyops.android.multiverse.core.domain.NotSubscribedException
import ru.tinyops.android.multiverse.core.domain.PostFetcher
import ru.tinyops.android.multiverse.core.domain.PostItem
import java.time.Duration
import java.time.Instant
import kotlin.test.assertFailsWith

class PostWatchServiceTest {
    private val store = FakePostSubscriptionStore()
    private val notifier = RecordingNotifier()

    @Test
    fun `subscribe stores the username and seeds current posts`() =
        runTest {
            val service = service(posts = listOf(post("p1")))

            service.subscribe("https://instagram.com/natgeo")

            assertEquals(listOf("natgeo"), store.usernames())
            assertTrue(store.hasSeenPost("natgeo", "p1"))
            assertTrue(notifier.posts.isEmpty())
        }

    @Test
    fun `duplicate subscribe is rejected by the store`() =
        runTest {
            val service = service()
            service.subscribe("natgeo")

            assertFailsWith<AlreadySubscribedException> { service.subscribe("natgeo") }
        }

    @Test
    fun `subscription limit is enforced`() =
        runTest {
            val first = service(limits = WatchLimits(maxSubscriptions = 1), username = "natgeo")
            first.subscribe("natgeo")

            assertFailsWith<WatchError.MaxSubscriptions> {
                service(limits = WatchLimits(maxSubscriptions = 1), username = "nasa").subscribe("nasa")
            }
        }

    @Test
    fun `resolver failure is surfaced`() =
        runTest {
            val service = service(resolverError = WatchError.UsernameNotFound())

            assertFailsWith<WatchError.UsernameNotFound> { service.subscribe("bad") }
        }

    @Test
    fun `unsubscribe removes the username`() =
        runTest {
            val service = service()
            service.subscribe("natgeo")

            service.unsubscribe("natgeo")

            assertTrue(store.usernames().isEmpty())
        }

    @Test
    fun `unsubscribe of an unknown username fails`() =
        runTest {
            assertFailsWith<NotSubscribedException> { service().unsubscribe("natgeo") }
        }

    @Test
    fun `poll notifies a fresh unseen post and marks it seen`() =
        runTest {
            store.addSubscription("natgeo")
            val service = service(posts = listOf(post("p1")))

            service.poll()

            assertEquals(listOf("p1"), notifier.posts.map { it.postId })
            assertTrue(store.hasSeenPost("natgeo", "p1"))
        }

    @Test
    fun `poll skips an already seen post`() =
        runTest {
            store.addSubscription("natgeo")
            store.markPostSeen("natgeo", "old1")
            val service = service(posts = listOf(post("old1")))

            service.poll()

            assertTrue(notifier.posts.isEmpty())
        }

    @Test
    fun `stale and timestamp-less posts are not notified`() =
        runTest {
            store.addSubscription("natgeo")
            val service =
                service(
                    posts =
                        listOf(
                            post("old", timestamp = FixedClock.instant.minus(Duration.ofHours(72))),
                            post("unknown", timestamp = Instant.EPOCH),
                            post("fresh", timestamp = FixedClock.instant.minus(Duration.ofHours(1))),
                        ),
                )

            service.poll()

            assertEquals(listOf("fresh"), notifier.posts.map { it.postId })
        }

    @Test
    fun `one failing username does not abort the cycle`() =
        runTest {
            store.addSubscription("failing")
            store.addSubscription("working")
            val fetcher =
                object : PostFetcher {
                    override suspend fun fetchPosts(username: String): List<PostItem> {
                        if (username == "failing") error("network")
                        return listOf(post("p1", username = "working"))
                    }
                }
            val service =
                PostWatchService(
                    store,
                    fetcher,
                    FixedStoryResolver("ignored"),
                    notifier,
                    clock = FixedClock.clock,
                )

            service.poll()

            assertEquals(listOf("p1"), notifier.posts.map { it.postId })
        }

    @Test
    fun `failed notification leaves the post unseen`() =
        runTest {
            store.addSubscription("natgeo")
            notifier.fail = true
            val service = service(posts = listOf(post("p1")))

            service.poll()

            assertTrue(!store.hasSeenPost("natgeo", "p1"))
        }

    @Test
    fun `poll cleans seen posts older than thirty days`() =
        runTest {
            service().poll()

            assertEquals(FixedClock.instant.minus(Duration.ofDays(30)), store.lastCleanupCutoff)
        }

    private fun service(
        posts: List<PostItem> = emptyList(),
        limits: WatchLimits = WatchLimits(),
        resolverError: Throwable? = null,
        username: String = "natgeo",
    ): PostWatchService {
        val fetcher =
            object : PostFetcher {
                override suspend fun fetchPosts(username: String): List<PostItem> = posts
            }
        return PostWatchService(
            store,
            fetcher,
            FixedStoryResolver(username, resolverError),
            notifier,
            limits,
            FixedClock.clock,
        )
    }

    private fun post(
        id: String,
        username: String = "natgeo",
        timestamp: Instant = FixedClock.instant.minus(Duration.ofHours(1)),
    ): PostItem =
        PostItem(
            postId = id,
            username = username,
            title = "Post $id",
            url = "https://www.instagram.com/p/$id/",
            timestamp = timestamp,
        )
}
