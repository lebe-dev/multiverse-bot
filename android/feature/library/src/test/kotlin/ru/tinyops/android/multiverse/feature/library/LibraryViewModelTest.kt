package ru.tinyops.android.multiverse.feature.library

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.PlayerMode
import ru.tinyops.android.multiverse.core.usecase.retention.RetentionService
import java.time.Clock
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {
    @get:Rule
    val mainRule = MainDispatcherRule()

    private val clock: Clock = Clock.fixed(testNow, ZoneOffset.UTC)

    @Test
    fun `exposes items and storage totals`() =
        runTest(mainRule.dispatcher) {
            val store =
                FakeMediaLibraryStore(
                    listOf(
                        testMedia("a", size = 100),
                        testMedia("b", size = 200, pinned = true),
                    ),
                )
            val viewModel = viewModel(store)

            advanceUntilIdle()

            assertEquals(setOf("a", "b"), viewModel.uiState.value.items.map { it.id }.toSet())
            assertEquals(300, viewModel.uiState.value.usedBytes)
            assertEquals(1_000, viewModel.uiState.value.maxBytes)
        }

    @Test
    fun `filters by kind and pin state`() =
        runTest(mainRule.dispatcher) {
            val store =
                FakeMediaLibraryStore(
                    listOf(
                        testMedia("video", type = MediaType.VIDEO),
                        testMedia("audio", type = MediaType.AUDIO),
                        testMedia("pinned", type = MediaType.PHOTO, pinned = true),
                    ),
                )
            val viewModel = viewModel(store)

            viewModel.setFilter(LibraryFilter.AUDIO)
            advanceUntilIdle()
            assertEquals(listOf("audio"), viewModel.uiState.value.visibleItems.map { it.id })

            viewModel.setFilter(LibraryFilter.PINNED)
            advanceUntilIdle()
            assertEquals(listOf("pinned"), viewModel.uiState.value.visibleItems.map { it.id })

            viewModel.setLayout(LibraryLayout.LIST)
            advanceUntilIdle()
            assertEquals(LibraryLayout.LIST, viewModel.uiState.value.layout)
        }

    @Test
    fun `toggles pin and emits an event`() =
        runTest(mainRule.dispatcher) {
            val store = FakeMediaLibraryStore(listOf(testMedia("a")))
            val viewModel = viewModel(store)
            val events = mutableListOf<LibraryEvent>()
            val job = launch { viewModel.events.collect { events.add(it) } }

            viewModel.togglePinned(store.items.getValue("a"))
            advanceUntilIdle()

            assertEquals(true, store.items.getValue("a").pinned)
            assertEquals(listOf<LibraryEvent>(LibraryEvent.PinChanged(true)), events)
            job.cancel()
        }

    @Test
    fun `marks an item as seen`() =
        runTest(mainRule.dispatcher) {
            val store = FakeMediaLibraryStore(listOf(testMedia("a")))
            val viewModel = viewModel(store)

            viewModel.markSeen(store.items.getValue("a"))
            advanceUntilIdle()

            assertEquals(true, store.items.getValue("a").seen)
        }

    @Test
    fun `deletes an item and emits an event`() =
        runTest(mainRule.dispatcher) {
            val store = FakeMediaLibraryStore(listOf(testMedia("a")))
            val viewModel = viewModel(store)
            val events = mutableListOf<LibraryEvent>()
            val job = launch { viewModel.events.collect { events.add(it) } }

            viewModel.deleteNow(store.items.getValue("a"))
            advanceUntilIdle()

            assertTrue(store.items.isEmpty())
            assertEquals(listOf<LibraryEvent>(LibraryEvent.Deleted), events)
            job.cancel()
        }

    @Test
    fun `pins and deletes every item of a grouped download`() =
        runTest(mainRule.dispatcher) {
            val store =
                FakeMediaLibraryStore(
                    listOf(
                        testMedia("a", groupId = "job-1"),
                        testMedia("b", groupId = "job-1"),
                    ),
                )
            val viewModel = viewModel(store)
            val events = mutableListOf<LibraryEvent>()
            val job = launch { viewModel.events.collect { events.add(it) } }

            viewModel.togglePinned(store.items.values.toList())
            advanceUntilIdle()
            assertTrue(store.items.values.all { it.pinned })

            viewModel.deleteItems(store.items.values.toList())
            advanceUntilIdle()

            assertTrue(store.items.isEmpty())
            assertEquals(
                listOf<LibraryEvent>(LibraryEvent.PinChanged(true), LibraryEvent.Deleted),
                events,
            )
            job.cancel()
        }

    @Test
    fun `cleans expired items and reports the count`() =
        runTest(mainRule.dispatcher) {
            val store =
                FakeMediaLibraryStore(
                    listOf(
                        testMedia("expired", expiresAt = testNow.minusSeconds(1)),
                        testMedia("fresh", expiresAt = testNow.plusSeconds(3_600)),
                    ),
                )
            val viewModel = viewModel(store)
            val events = mutableListOf<LibraryEvent>()
            val job = launch { viewModel.events.collect { events.add(it) } }

            viewModel.cleanExpired()
            advanceUntilIdle()

            assertEquals(setOf("fresh"), store.items.keys)
            assertEquals(listOf<LibraryEvent>(LibraryEvent.Cleaned(1)), events)
            job.cancel()
        }

    @Test
    fun `deletes all videos and keeps other media`() =
        runTest(mainRule.dispatcher) {
            val store =
                FakeMediaLibraryStore(
                    listOf(
                        testMedia("video"),
                        testMedia("pinned-video", pinned = true),
                        testMedia("audio", type = MediaType.AUDIO),
                    ),
                )
            val viewModel = viewModel(store)
            val events = mutableListOf<LibraryEvent>()
            val job = launch { viewModel.events.collect { events.add(it) } }

            viewModel.deleteAllVideos()
            advanceUntilIdle()

            assertEquals(setOf("audio"), store.items.keys)
            assertEquals(listOf<LibraryEvent>(LibraryEvent.AllVideosDeleted(2)), events)
            job.cancel()
        }

    @Test
    fun `reports failures as operation failed`() =
        runTest(mainRule.dispatcher) {
            val store = FakeMediaLibraryStore(listOf(testMedia("a")))
            val viewModel = viewModel(store)
            val events = mutableListOf<LibraryEvent>()
            val job = launch { viewModel.events.collect { events.add(it) } }
            store.failure = IllegalStateException("boom")

            viewModel.togglePinned(store.items.getValue("a"))
            advanceUntilIdle()

            assertEquals(listOf<LibraryEvent>(LibraryEvent.OperationFailed), events)
            job.cancel()
        }

    @Test
    fun `exposes the configured player mode`() =
        runTest(mainRule.dispatcher) {
            val viewModel =
                viewModel(
                    FakeMediaLibraryStore(),
                    settings = AppSettings(playerMode = PlayerMode.SYSTEM_CHOOSER),
                )

            advanceUntilIdle()

            assertEquals(PlayerMode.SYSTEM_CHOOSER, viewModel.uiState.value.playerMode)
        }

    @Test
    fun `exposes the configured resume threshold`() =
        runTest(mainRule.dispatcher) {
            val viewModel =
                viewModel(
                    FakeMediaLibraryStore(),
                    settings = AppSettings(resumePlaybackMinDurationMs = 300_000),
                )

            advanceUntilIdle()

            assertEquals(300_000L, viewModel.uiState.value.resumePlaybackMinDurationMs)
        }

    @Test
    fun `toggles selection selects all and clears`() =
        runTest(mainRule.dispatcher) {
            val store =
                FakeMediaLibraryStore(
                    listOf(
                        testMedia("a"),
                        testMedia("b"),
                    ),
                )
            val viewModel = viewModel(store)
            advanceUntilIdle()

            viewModel.toggleSelection("item:a")
            advanceUntilIdle()
            assertEquals(setOf("item:a"), viewModel.uiState.value.selectedEntryIds)
            assertTrue(viewModel.uiState.value.isSelectionMode)

            viewModel.selectAllVisible()
            advanceUntilIdle()
            assertEquals(setOf("item:a", "item:b"), viewModel.uiState.value.selectedEntryIds)

            viewModel.selectAllVisible()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.selectedEntryIds.isEmpty())

            viewModel.toggleSelection("item:b")
            advanceUntilIdle()
            viewModel.clearSelection()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.selectedEntryIds.isEmpty())
        }

    @Test
    fun `clears selection on filter switch and prunes deleted items`() =
        runTest(mainRule.dispatcher) {
            val store =
                FakeMediaLibraryStore(
                    listOf(
                        testMedia("video", type = MediaType.VIDEO),
                        testMedia("audio", type = MediaType.AUDIO),
                    ),
                )
            val viewModel = viewModel(store)
            advanceUntilIdle()

            viewModel.toggleSelection("item:video")
            advanceUntilIdle()
            assertEquals(setOf("item:video"), viewModel.uiState.value.selectedEntryIds)

            viewModel.setFilter(LibraryFilter.AUDIO)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.selectedEntryIds.isEmpty())

            viewModel.toggleSelection("item:audio")
            advanceUntilIdle()
            assertEquals(setOf("item:audio"), viewModel.uiState.value.selectedEntryIds)

            viewModel.deleteNow(store.items.getValue("audio"))
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.selectedEntryIds.isEmpty())
        }

    @Test
    fun `ignores selection toggle for non-visible entries`() =
        runTest(mainRule.dispatcher) {
            val store =
                FakeMediaLibraryStore(
                    listOf(
                        testMedia("video", type = MediaType.VIDEO),
                        testMedia("audio", type = MediaType.AUDIO),
                    ),
                )
            val viewModel = viewModel(store)
            viewModel.setFilter(LibraryFilter.VIDEOS)
            advanceUntilIdle()

            viewModel.toggleSelection("item:audio")
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.selectedEntryIds.isEmpty())
        }

    @Test
    fun `ignores pin toggle for an empty selection`() =
        runTest(mainRule.dispatcher) {
            val store = FakeMediaLibraryStore(listOf(testMedia("a")))
            val viewModel = viewModel(store)
            val events = mutableListOf<LibraryEvent>()
            val job = launch { viewModel.events.collect { events.add(it) } }

            viewModel.togglePinned(emptyList())
            advanceUntilIdle()

            assertTrue(events.isEmpty())
            job.cancel()
        }

    private fun viewModel(
        store: FakeMediaLibraryStore,
        settings: AppSettings = AppSettings(maxCacheBytes = 1_000),
    ): LibraryViewModel {
        val repository = FakeSettingsRepository(settings)
        val retention =
            RetentionService(
                library = store,
                settings = repository,
                files = FakeLibraryFileStore(),
                clock = clock,
                ioDispatcher = Dispatchers.Unconfined,
            )
        return LibraryViewModel(store, retention, repository, clock)
    }
}
