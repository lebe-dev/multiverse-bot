package ru.tinyops.android.multiverse.feature.library

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.feature.library.storage.ExternalMediaViewer
import ru.tinyops.android.multiverse.feature.library.storage.MediaFileUriProvider

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExternalMediaViewerTest {
    private val viewer =
        ExternalMediaViewer(
            MediaFileUriProvider { file ->
                Uri.parse("content://test.provider/library/${file.name}")
            },
        )

    @Test
    fun `opens the file with the resolved mime type and read permission`() {
        val media = testMedia("a", title = "Clip title")

        val intent = viewer.create(media)

        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("video/mp4", intent.type)
        assertEquals(Uri.parse("content://test.provider/library/file"), intent.data)
        assertEquals("Clip title", intent.clipData?.description?.label)
        assertNotNull(intent.clipData)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }
}
