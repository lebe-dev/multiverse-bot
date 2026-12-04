package ru.tinyops.android.multiverse.feature.library

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.core.usecase.download.StagedItem
import ru.tinyops.android.multiverse.feature.library.storage.AppMediaStorage
import java.io.File
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppMediaStorageTest {
    private lateinit var storage: AppMediaStorage

    @Before
    fun setUp() {
        storage = AppMediaStorage(ApplicationProvider.getApplicationContext())
    }

    @Test
    fun `creates the library root with a nomedia marker`() {
        assertTrue(storage.libraryRoot.isDirectory)
        assertTrue(File(storage.libraryRoot, ".nomedia").isFile)
    }

    @Test
    fun `commits scratch files into the item directory`() {
        val scratch = storage.scratchDirectory("job-commit")
        val video = File(scratch, "video.mp4").apply { writeText("video") }
        val thumb = File(scratch, "thumb.jpg").apply { writeText("thumb") }

        val committed = storage.commitItem("job-commit", "item-commit", listOf(video, thumb))

        val directory = storage.libraryDirectory("item-commit")
        assertEquals(
            listOf(File(directory, "video.mp4"), File(directory, "thumb.jpg")),
            committed,
        )
        assertEquals("video", File(directory, "video.mp4").readText())
        assertFalse(video.exists())
        assertFalse(scratch.exists())
    }

    @Test
    fun `commits subtitle sidecars with the item`() {
        val scratch = storage.scratchDirectory("job-subs")
        val video = File(scratch, "video.mp4").apply { writeText("video") }
        val subtitle = File(scratch, "video.ru.vtt").apply { writeText("WEBVTT") }

        storage.commitItems(
            "job-subs",
            listOf(StagedItem(itemId = "item-subs", mediaFile = video, extraFiles = listOf(subtitle))),
        )

        val directory = storage.libraryDirectory("item-subs")
        assertEquals("WEBVTT", File(directory, "video.ru.vtt").readText())
        assertFalse(subtitle.exists())
    }

    @Test
    fun `sanitizes unsafe item and file names`() {
        val scratch = storage.scratchDirectory("../job")
        val file = File(scratch, "../unsafe name.mp4").apply { writeText("x") }

        val committed = storage.commitItem("../job", "../item", listOf(file))

        assertEquals(storage.libraryDirectory(".._item"), committed.single().parentFile)
        assertEquals("unsafe_name.mp4", committed.single().name)
    }

    @Test
    fun `deletes item files and directory`() {
        val scratch = storage.scratchDirectory("job-delete")
        val file = File(scratch, "video.mp4").apply { writeText("x") }
        val committed = storage.commitItem("job-delete", "item-delete", listOf(file)).single()

        assertTrue(storage.exists(committed.absolutePath))
        assertEquals(1, storage.deleteFiles(listOf(committed.absolutePath)))
        assertEquals(0, storage.deleteFiles(listOf(committed.absolutePath)))
        assertTrue(storage.deleteItemDirectory("item-delete"))
        assertFalse(storage.libraryDirectory("item-delete").exists())
    }

    @Test
    fun `sweeps only stale scratch directories`() {
        val old = storage.scratchDirectory("old-job")
        val fresh = storage.scratchDirectory("fresh-job")
        val cutoff = Instant.ofEpochMilli(System.currentTimeMillis() - 2 * 3_600_000)
        old.setLastModified(cutoff.minusSeconds(3_600).toEpochMilli())
        fresh.setLastModified(System.currentTimeMillis())

        assertEquals(1, storage.sweepScratch(cutoff))

        assertFalse(old.exists())
        assertTrue(fresh.exists())
        storage.clearScratch("fresh-job")
    }

    @Test
    fun `partial commit failure rolls back already moved item directories`() {
        val scratch = storage.scratchDirectory("job-rollback")
        val first = File(scratch, "first.mp4").apply { writeText("first") }
        val missing = File(scratch, "missing.mp4")

        val error =
            runCatching {
                storage.commitItems(
                    "job-rollback",
                    listOf(
                        StagedItem(itemId = "item-1", mediaFile = first),
                        StagedItem(itemId = "item-2", mediaFile = missing),
                    ),
                )
            }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertFalse(storage.libraryDirectory("item-1").exists())
        assertFalse(storage.libraryDirectory("item-2").exists())
        storage.clearScratch("job-rollback")
    }
}
