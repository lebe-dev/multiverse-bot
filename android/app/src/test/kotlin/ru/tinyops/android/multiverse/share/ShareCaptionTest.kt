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
        assertNull(shareSubject(emptyList()))
    }

    @Test
    fun `removes title and description when title removal is on`() {
        val media =
            testMedia(
                title = "The mother of the year.",
                description = "Watch until the end.",
                sourceUrl = " https://www.threads.com/share/_2vHiZDvL ",
            )
        val options = ShareCaptionOptions(removeTitle = true)

        assertEquals("https://www.threads.com/share/_2vHiZDvL", shareCaption(listOf(media), options))
        assertNull(shareSubject(listOf(media), options))
    }

    @Test
    fun `returns null when title removal is on and the source link is blank`() {
        val media =
            testMedia(
                title = "The mother of the year.",
                description = "Watch until the end.",
                sourceUrl = "   ",
            )
        val options = ShareCaptionOptions(removeTitle = true)

        assertNull(shareCaption(listOf(media), options))
        assertNull(shareSubject(listOf(media), options))
    }

    @Test
    fun `keeps the source link untouched when title removal is on`() {
        val media =
            testMedia(
                title = "Title",
                description = "Text",
                sourceUrl = "https://example.com/\uD83D\uDD25/post",
            )
        val options = ShareCaptionOptions(removeTitle = true, removeEmojis = true)

        assertEquals("https://example.com/\uD83D\uDD25/post", shareCaption(listOf(media), options))
    }

    @Test
    fun `strips emojis from the title and description only`() {
        val media =
            testMedia(
                title = "\uD83D\uDD25 The mother of the year.",
                description = "Watch until the end \uD83C\uDF89",
                sourceUrl = "https://example.com/\uD83D\uDD25/post",
            )
        val options = ShareCaptionOptions(removeEmojis = true)

        assertEquals(
            "The mother of the year.\n\nWatch until the end\n\nhttps://example.com/\uD83D\uDD25/post",
            shareCaption(listOf(media), options),
        )
    }

    @Test
    fun `drops an emoji only title from the caption and the subject`() {
        val media =
            testMedia(
                title = "\uD83D\uDD25\uD83D\uDE00 ",
                description = "Watch until the end.",
                sourceUrl = "https://example.com/post",
            )
        val options = ShareCaptionOptions(removeEmojis = true)

        assertEquals(
            "Watch until the end.\n\nhttps://example.com/post",
            shareCaption(listOf(media), options),
        )
        assertNull(shareSubject(listOf(media), options))
    }

    @Test
    fun `deduplicates parts that become equal after emoji removal`() {
        val media =
            testMedia(
                title = "Same text \uD83C\uDF89",
                description = " Same text ",
                sourceUrl = "https://example.com/post",
            )
        val options = ShareCaptionOptions(removeEmojis = true)

        assertEquals("Same text\n\nhttps://example.com/post", shareCaption(listOf(media), options))
    }

    @Test
    fun `builds the subject from the trimmed title`() {
        val media = testMedia(title = " The mother of the year. ", description = "", sourceUrl = "url")

        assertEquals("The mother of the year.", shareSubject(listOf(media)))
    }

    @Test
    fun `strips emojis from the subject`() {
        val media = testMedia(title = "\uD83D\uDD25 Hot take", description = "", sourceUrl = "url")
        val options = ShareCaptionOptions(removeEmojis = true)

        assertEquals("Hot take", shareSubject(listOf(media), options))
    }

    @Test
    fun `returns null subject for a blank title`() {
        val media = testMedia(title = "   ", description = "", sourceUrl = "url")

        assertNull(shareSubject(listOf(media)))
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
