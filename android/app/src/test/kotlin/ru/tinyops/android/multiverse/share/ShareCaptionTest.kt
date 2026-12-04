package ru.tinyops.android.multiverse.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import java.time.Instant

class ShareCaptionTest {
    @Test
    fun `joins the title, the post text, and the source link`() {
        val media =
            testMedia(
                title = "The mother of the year.",
                description = "Watch until the end.",
                sourceUrl = "https://www.threads.com/share/_2vHiZDvL",
            )

        assertEquals(
            "The mother of the year.\n\nWatch until the end.\n\nhttps://www.threads.com/share/_2vHiZDvL",
            shareCaption(listOf(media)),
        )
    }

    @Test
    fun `skips blank parts and repetitions`() {
        val media =
            testMedia(
                title = "Same text",
                description = " Same text ",
                sourceUrl = "https://example.com/post",
            )

        assertEquals("Same text\n\nhttps://example.com/post", shareCaption(listOf(media)))
    }

    @Test
    fun `returns null without items`() {
        assertNull(shareCaption(emptyList()))
    }

    private fun testMedia(
        title: String,
        description: String,
        sourceUrl: String,
    ): DownloadedMedia =
        DownloadedMedia(
            id = "item",
            sourceUrl = sourceUrl,
            platform = Platform.THREADS,
            title = title,
            description = description,
            mediaType = MediaType.VIDEO,
            filePath = "/library/item/video.mp4",
            createdAt = Instant.EPOCH,
        )
}
