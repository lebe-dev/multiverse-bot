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
import ru.tinyops.android.multiverse.core.database.store.RoomSubscriptionStore
import ru.tinyops.android.multiverse.core.domain.AlreadySubscribedException
import ru.tinyops.android.multiverse.core.domain.NotSubscribedException
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoomSubscriptionStoreTest {
    private lateinit var database: MultiverseDatabase
    private lateinit var store: RoomSubscriptionStore

    @Before
    fun setUp() {
        database =
            Room.inMemoryDatabaseBuilder(
                ApplicationProvider.getApplicationContext(),
                MultiverseDatabase::class.java,
            ).allowMainThreadQueries().build()
        store = RoomSubscriptionStore(database, database.youtubeSubscriptionDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `adds and observes subscriptions`() =
        runTest {
            store.addSubscription("UC1", "First")
            store.addSubscription("UC2", "Second")

            val subscriptions = store.observeSubscriptions().first()

            assertEquals(listOf("UC1", "UC2"), subscriptions.map { it.channelId })
            assertEquals(listOf("UC1", "UC2"), store.channelIds())
        }

    @Test
    fun `rejects duplicate subscription`() =
        runTest {
            store.addSubscription("UC1", "First")

            expectFailure<AlreadySubscribedException> {
                store.addSubscription("UC1", "Duplicate")
            }

            assertEquals("First", store.subscriptions().single().channelName)
        }

    @Test
    fun `rejects removing unknown subscription`() =
        runTest {
            expectFailure<NotSubscribedException> {
                store.removeSubscription("missing")
            }
        }

    @Test
    fun `removes subscription and its seen markers`() =
        runTest {
            store.addSubscription("UC1", "First")
            store.markVideoSeen("UC1", "video-1")
            assertTrue(store.hasSeenVideo("UC1", "video-1"))

            store.removeSubscription("UC1")

            assertTrue(store.subscriptions().isEmpty())
            assertFalse(store.hasSeenVideo("UC1", "video-1"))
        }

    @Test
    fun `seen markers are idempotent and cleaned by age`() =
        runTest {
            store.markVideoSeen("UC1", "video-1")
            store.markVideoSeen("UC1", "video-1")
            assertTrue(store.hasSeenVideo("UC1", "video-1"))

            val removed = store.cleanupSeen(Instant.now().plusSeconds(60))

            assertEquals(1, removed)
            assertFalse(store.hasSeenVideo("UC1", "video-1"))
            assertEquals(0, store.cleanupSeen(Instant.now().plusSeconds(120)))
        }
}
