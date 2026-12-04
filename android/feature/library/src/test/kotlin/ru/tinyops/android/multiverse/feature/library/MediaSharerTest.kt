package ru.tinyops.android.multiverse.feature.library

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.feature.library.storage.MediaFileUriProvider
import ru.tinyops.android.multiverse.feature.library.storage.MediaSharer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MediaSharerTest {
    private val sharer =
        MediaSharer(
            MediaFileUriProvider { file ->
                Uri.parse("content://test.provider/library/${file.name}")
            },
        )

    @Test
    fun `shares the file with read permission`() {
        val media = testMedia("a", title = "Clip title")

        val intent = sharer.create(media, includeCaption = false)

        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("video/mp4", intent.type)
        assertEquals(
            Uri.parse("content://test.provider/library/file"),
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java),
        )
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals("Clip title", intent.clipData?.description?.label)
        assertNotNull(intent.clipData)
        assertNull(intent.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun `adds the title when captions are enabled`() {
        val intent = sharer.create(testMedia("a", title = "Clip title"), includeCaption = true)

        assertEquals("Clip title", intent.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun `does not add an empty caption`() {
        val intent = sharer.create(testMedia("a", title = " "), includeCaption = true)

        assertNull(intent.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun `shares several files in one intent`() {
        val intent =
            sharer.create(
                listOf(testMedia("a", title = "Clip title"), testMedia("b")),
                includeCaption = true,
            )

        assertEquals(Intent.ACTION_SEND_MULTIPLE, intent.action)
        assertEquals("video/mp4", intent.type)
        assertEquals(
            listOf(
                Uri.parse("content://test.provider/library/file"),
                Uri.parse("content://test.provider/library/file"),
            ),
            IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java),
        )
        assertEquals(2, intent.clipData?.itemCount)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals("Clip title", intent.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun `falls back to any type when the files differ`() {
        val intent =
            sharer.create(
                listOf(testMedia("a"), testMedia("b", type = MediaType.AUDIO)),
                includeCaption = false,
            )

        assertEquals("*/*", intent.type)
    }
}
