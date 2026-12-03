package ru.tinyops.android.multiverse.feature.library

import android.Manifest
import android.app.Application
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.feature.library.storage.ExportResult
import ru.tinyops.android.multiverse.feature.library.storage.MediaExporter
import java.io.File
import java.time.Instant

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

    @Test
    @Config(sdk = [28])
    fun `legacy export needs the write permission`() {
        val source = File(context.cacheDir, "legacy-source.mp4").apply { writeText("data") }
        val exporter = MediaExporter(context, store)

        val result = runBlocking { exporter.export(testMedia("legacy").copy(filePath = source.absolutePath)) }

        assertEquals(ExportResult.PermissionRequired, result)
    }

    @Test
    @Config(sdk = [28])
    fun `legacy export copies into the public movies directory`() {
        shadowOf(context).grantPermissions(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        val source = File(context.cacheDir, "legacy-source.mp4").apply { writeText("data") }
        val media =
            testMedia("legacy-success", title = "Legacy clip").copy(
                filePath = source.absolutePath,
                expiresAt = Instant.now().plusSeconds(3_600),
            )
        val exporter = MediaExporter(context, store)

        val result = runBlocking { exporter.export(media) }

        assertTrue(result is ExportResult.Exported)
        val exported = result as ExportResult.Exported
        assertTrue(exported.uri.path.orEmpty().endsWith("Movies/Multiverse/Legacy clip.mp4"))
        assertTrue(store.exported.contains("legacy-success"))
        assertTrue(File(exported.uri.path!!).isFile)
    }
}
