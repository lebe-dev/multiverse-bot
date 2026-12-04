package ru.tinyops.android.multiverse.feature.library

import android.app.Application
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.feature.library.storage.ExportResult
import ru.tinyops.android.multiverse.feature.library.storage.MediaExporter

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MediaExporterTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val store = FakeMediaLibraryStore()

    @Test
    fun `missing source reports a missing file`() {
        val exporter = MediaExporter(context, store)
        val media = testMedia("missing").copy(filePath = "/missing/file.mp4")

        val result = runBlocking { exporter.export(media) }

        assertEquals(ExportResult.SourceMissing, result)
    }

    @Test
    fun `maps media kinds to gallery collections`() {
        val exporter = MediaExporter(context, store)

        assertEquals(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            exporter.targetFor(testMedia("video")).collection,
        )
        assertEquals(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            exporter.targetFor(testMedia("audio", type = MediaType.AUDIO)).collection,
        )
        assertEquals(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            exporter.targetFor(testMedia("photo", type = MediaType.PHOTO)).collection,
        )
        assertEquals(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            exporter.targetFor(testMedia("gif", type = MediaType.ANIMATION)).collection,
        )
    }
}
