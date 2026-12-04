package ru.tinyops.android.multiverse.core.usecase.watch

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.time.Instant

class FileWatcherStateStoreTest {
    @TempDir
    lateinit var directory: File

    private val now = Instant.parse("2026-03-01T12:00:00Z")

    @Test
    fun `events and poll times survive a reload`() =
        runTest {
            val file = File(directory, "watcher-state.json")
            val store = FileWatcherStateStore(file)
            store.addEvent(event("yt:1"))
            store.markChecked(WatcherKind.YOUTUBE, now)

            val reloaded = FileWatcherStateStore(file)

            assertEquals(listOf("yt:1"), reloaded.events.value.map { it.id })
            assertEquals(now, reloaded.lastChecked.value[WatcherKind.YOUTUBE])
        }

    @Test
    fun `the same event id is not duplicated`() =
        runTest {
            val store = FileWatcherStateStore(File(directory, "state.json"))
            store.addEvent(event("yt:1", title = "first"))
            store.addEvent(event("yt:1", title = "second"))

            assertEquals(1, store.events.value.size)
            assertEquals("second", store.events.value.first().title)
        }

    @Test
    fun `event list is capped`() =
        runTest {
            val store = FileWatcherStateStore(File(directory, "state.json"), maxEvents = 2)
            store.addEvent(event("1"))
            store.addEvent(event("2"))
            store.addEvent(event("3"))

            assertEquals(listOf("3", "2"), store.events.value.map { it.id })
        }

    @Test
    fun `clear removes events but keeps poll times`() =
        runTest {
            val store = FileWatcherStateStore(File(directory, "state.json"))
            store.addEvent(event("1"))
            store.markChecked(WatcherKind.INSTAGRAM_STORIES, now)

            store.clearEvents()

            assertTrue(store.events.value.isEmpty())
            assertEquals(now, store.lastChecked.value[WatcherKind.INSTAGRAM_STORIES])
        }

    @Test
    fun `corrupt state is ignored`() =
        runTest {
            val file = File(directory, "state.json")
            file.writeText("{not json")
            val store = FileWatcherStateStore(file)

            assertTrue(store.events.value.isEmpty())
            assertTrue(store.lastChecked.value.isEmpty())
        }

    @Test
    fun `partially malformed entries do not wipe valid state and null fields stay empty`() =
        runTest {
            val file = File(directory, "state.json")
            file.writeText(
                """
                {
                  "events": [
                    "not-an-object",
                    {"id": "yt:1", "kind": "YOUTUBE", "title": null, "subtitle": null, "url": null, "detectedAt": ${now.toEpochMilli()}}
                  ],
                  "lastChecked": {
                    "YOUTUBE": ${now.toEpochMilli()},
                    "INSTAGRAM_POSTS": "bad"
                  }
                }
                """.trimIndent(),
            )
            val store = FileWatcherStateStore(file)

            val loaded = store.events.value.single()
            assertEquals("yt:1", loaded.id)
            assertEquals("", loaded.title)
            assertEquals("", loaded.subtitle)
            assertEquals("", loaded.url)
            assertEquals(mapOf(WatcherKind.YOUTUBE to now), store.lastChecked.value)
        }

    private fun event(
        id: String,
        title: String = "Title",
    ): WatcherEvent =
        WatcherEvent(
            id = id,
            kind = WatcherKind.YOUTUBE,
            title = title,
            subtitle = "Channel",
            url = "https://www.youtube.com/watch?v=$id",
            detectedAt = now,
        )
}
