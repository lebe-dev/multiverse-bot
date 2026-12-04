package ru.tinyops.android.multiverse.core.usecase.watch

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.tinyops.android.multiverse.core.domain.AlreadySubscribedException
import ru.tinyops.android.multiverse.core.domain.NotSubscribedException
import ru.tinyops.android.multiverse.core.domain.StoryFetcher
import ru.tinyops.android.multiverse.core.domain.StoryItem
import ru.tinyops.android.multiverse.core.domain.StoryMedia
import java.time.Duration
import java.time.Instant
import kotlin.test.assertFailsWith

class StoryWatchServiceTest {
    private val store = FakeStorySubscriptionStore()
    private val notifier = RecordingNotifier()

    @Test
    fun `subscribe stores the username and seeds current stories`() =
        runTest {
            val service = service(stories = listOf(story("s1")))

            service.subscribe("https://instagram.com/natgeo")

            assertEquals(listOf("natgeo"), store.usernames())
            assertTrue(store.hasSeenStory("natgeo", "s1"))
            assertTrue(notifier.stories.isEmpty())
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
    fun `poll notifies an unseen story and marks it seen`() =
        runTest {
            store.addSubscription("natgeo")
            val service = service(stories = listOf(story("new1")))

            service.poll()

            assertEquals(listOf("new1"), notifier.stories.map { it.storyId })
            assertTrue(store.hasSeenStory("natgeo", "new1"))
        }

    @Test
    fun `poll skips an already seen story`() =
        runTest {
            store.addSubscription("natgeo")
            store.markStorySeen("natgeo", "old1")
            val service = service(stories = listOf(story("old1")))

            service.poll()

            assertTrue(notifier.stories.isEmpty())
        }

    @Test
    fun `one failing username does not abort the cycle`() =
        runTest {
            store.addSubscription("failing")
            store.addSubscription("working")
            val fetcher =
                object : StoryFetcher {
                    override suspend fun fetchStoryIds(username: String): List<StoryItem> {
                        if (username == "failing") error("network")
                        return listOf(story("s1", username = "working"))
                    }

                    override suspend fun downloadStory(
                        username: String,
                        storyId: String,
                    ): StoryMedia = error("not used")
                }
            val service =
                StoryWatchService(
                    store,
                    fetcher,
                    FixedStoryResolver("ignored"),
                    notifier,
                    clock = FixedClock.clock,
                )

            service.poll()

            assertEquals(listOf("s1"), notifier.stories.map { it.storyId })
        }

    @Test
    fun `failed notification leaves the story unseen`() =
        runTest {
            store.addSubscription("natgeo")
            notifier.fail = true
            val service = service(stories = listOf(story("s1")))

            service.poll()

            assertTrue(!store.hasSeenStory("natgeo", "s1"))
        }

    @Test
    fun `poll cleans seen stories older than three days`() =
        runTest {
            val service = service()
            service.poll()

            assertEquals(FixedClock.instant.minus(Duration.ofDays(3)), store.lastCleanupCutoff)
        }

    private fun service(
        stories: List<StoryItem> = emptyList(),
        limits: WatchLimits = WatchLimits(),
        resolverError: Throwable? = null,
        username: String = "natgeo",
    ): StoryWatchService {
        val fetcher =
            object : StoryFetcher {
                override suspend fun fetchStoryIds(username: String): List<StoryItem> = stories

                override suspend fun downloadStory(
                    username: String,
                    storyId: String,
                ): StoryMedia = error("not used")
            }
        return StoryWatchService(
            store,
            fetcher,
            FixedStoryResolver(username, resolverError),
            notifier,
            limits,
            FixedClock.clock,
        )
    }

    private fun story(
        id: String,
        username: String = "natgeo",
        timestamp: Instant = FixedClock.instant.minus(Duration.ofHours(1)),
    ): StoryItem = StoryItem(id, username, timestamp)
}
