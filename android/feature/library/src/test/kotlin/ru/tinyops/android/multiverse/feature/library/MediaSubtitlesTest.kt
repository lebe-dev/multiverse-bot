package ru.tinyops.android.multiverse.feature.library

import androidx.media3.common.MimeTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MediaSubtitlesTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `reads subtitle language and mime type from sidecar names`() {
        val video = File(temporaryFolder.root, "clip.mp4").apply { writeText("video") }
        File(temporaryFolder.root, "clip.ru.vtt").writeText("WEBVTT")
        File(temporaryFolder.root, "clip.en-orig.srt").writeText("1")
        File(temporaryFolder.root, "notes.txt").writeText("ignored")

        val subtitles = subtitlesFor(video.absolutePath)

        assertEquals(listOf("English (auto)", "Russian"), subtitles.map { it.label })
        assertEquals(listOf(MimeTypes.APPLICATION_SUBRIP, MimeTypes.TEXT_VTT), subtitles.map { it.mimeType })
        assertEquals(listOf("en-orig", "ru"), subtitles.map { it.language })
    }

    @Test
    fun `ignores empty subtitle files`() {
        val video = File(temporaryFolder.root, "clip.mp4").apply { writeText("video") }
        File(temporaryFolder.root, "clip.ru.vtt").createNewFile()

        assertTrue(subtitlesFor(video.absolutePath).isEmpty())
    }
}
