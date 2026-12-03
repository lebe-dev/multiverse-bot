package ru.tinyops.android.multiverse.core.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.core.database.store.RoomPostSubscriptionStore
import ru.tinyops.android.multiverse.core.database.store.RoomStorySubscriptionStore
import ru.tinyops.android.multiverse.core.domain.AlreadySubscribedException
import ru.tinyops.android.multiverse.core.domain.NotSubscribedException
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoomInstagramSubscriptionStoresTest {
    private lateinit var database: MultiverseDatabase
    private lateinit var stories: RoomStorySubscriptionStore
    private lateinit var posts: RoomPostSubscriptionStore

    @Before
    fun setUp() {
        database =
            Room.inMemoryDatabaseBuilder(
                ApplicationProvider.getApplicationContext(),
                MultiverseDatabase::class.java,
            ).allowMainThreadQueries().build()
        stories = RoomStorySubscriptionStore(database, database.storySubscriptionDao())
        posts = RoomPostSubscriptionStore(database, database.postSubscriptionDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `story subscriptions support add, duplicate and remove`() =
        runTest {
            stories.addSubscription("alice")
            assertEquals(listOf("alice"), stories.observeSubscriptions().first().map { it.username })

            expectFailure<AlreadySubscribedException> { stories.addSubscription("alice") }

            stories.markStorySeen("alice", "story-1")
            assertTrue(stories.hasSeenStory("alice", "story-1"))

            stories.removeSubscription("alice")
            assertTrue(stories.subscriptions().isEmpty())
            assertFalse(stories.hasSeenStory("alice", "story-1"))
            expectFailure<NotSubscribedException> { stories.removeSubscription("alice") }
        }

    @Test
    fun `post subscriptions support add, duplicate and remove`() =
        runTest {
            posts.addSubscription("bob")
            assertEquals(listOf("bob"), posts.usernames())

            expectFailure<AlreadySubscribedException> { posts.addSubscription("bob") }

            posts.markPostSeen("bob", "post-1")
            assertTrue(posts.hasSeenPost("bob", "post-1"))

            posts.removeSubscription("bob")
            assertTrue(posts.subscriptions().isEmpty())
            assertFalse(posts.hasSeenPost("bob", "post-1"))
            expectFailure<NotSubscribedException> { posts.removeSubscription("bob") }
        }

    @Test
    fun `seen cleanup respects the threshold`() =
        runTest {
            stories.markStorySeen("alice", "story-old")
            assertEquals(1, stories.cleanupSeen(Instant.now().plusSeconds(60)))
            assertEquals(0, stories.cleanupSeen(Instant.now().plusSeconds(60)))

            posts.markPostSeen("bob", "post-old")
            assertEquals(1, posts.cleanupSeen(Instant.now().plusSeconds(60)))
            assertEquals(0, posts.cleanupSeen(Instant.now().plusSeconds(60)))
        }
}
