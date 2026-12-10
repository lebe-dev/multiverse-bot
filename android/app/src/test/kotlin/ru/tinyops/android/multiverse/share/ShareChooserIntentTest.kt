package ru.tinyops.android.multiverse.share

import android.content.Intent
import androidx.activity.ComponentActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.feature.library.storage.MediaShareIntentFactory
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ShareChooserIntentTest {
    private val activity: ComponentActivity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()

    @Test
    fun `title removal keeps only the source link and drops the subject`() {
        val media = media(sourceUrl = " https://www.threads.com/share/_2vHiZDvL ")

        share(listOf(media), includeCaption = true, options = ShareCaptionOptions(removeTitle = true))

        val send = sendIntent()
        assertEquals("https://www.threads.com/share/_2vHiZDvL", send.getStringExtra(Intent.EXTRA_TEXT))
        assertFalse(send.hasExtra(Intent.EXTRA_SUBJECT))
    }

    @Test
    fun `title removal with a blank source link sends neither text nor subject`() {
        val media = media(sourceUrl = "   ")

        share(listOf(media), includeCaption = true, options = ShareCaptionOptions(removeTitle = true))

        val send = sendIntent()
        assertFalse(send.hasExtra(Intent.EXTRA_TEXT))
        assertFalse(send.hasExtra(Intent.EXTRA_SUBJECT))
    }

    @Test
    fun `title removal with caption sharing off sends neither text nor subject`() {
        val media = media(sourceUrl = "https://www.threads.com/share/_2vHiZDvL")

        share(listOf(media), includeCaption = false, options = ShareCaptionOptions(removeTitle = true))

        val send = sendIntent()
        assertFalse(send.hasExtra(Intent.EXTRA_TEXT))
        assertFalse(send.hasExtra(Intent.EXTRA_SUBJECT))
    }

    @Test
    fun `emoji removal strips the text and the subject and keeps the source link`() {
        val media =
            media(
                sourceUrl = "https://example.com/\uD83D\uDD25/post",
                title = "\uD83D\uDD25 Hot take",
                description = "Watch until the end \uD83C\uDF89",
            )

        share(listOf(media), includeCaption = true, options = ShareCaptionOptions(removeEmojis = true))

        val send = sendIntent()
        assertEquals(
            "Hot take\n\nWatch until the end\n\nhttps://example.com/\uD83D\uDD25/post",
            send.getStringExtra(Intent.EXTRA_TEXT),
        )
        assertEquals("Hot take", send.getStringExtra(Intent.EXTRA_SUBJECT))
    }

    @Test
    fun `default share joins the title, the post text, and the source link`() {
        val media = media(sourceUrl = "https://example.com/post")

        share(listOf(media), includeCaption = true, options = ShareCaptionOptions())

        val send = sendIntent()
        assertEquals(
            "The mother of the year.\n\nWatch until the end.\n\nhttps://example.com/post",
            send.getStringExtra(Intent.EXTRA_TEXT),
        )
        assertEquals("The mother of the year.", send.getStringExtra(Intent.EXTRA_SUBJECT))
    }

    @Test
    fun `chooser without caption keeps the subject only`() {
        val media = media(sourceUrl = "https://example.com/post")

        share(listOf(media), includeCaption = false, options = ShareCaptionOptions())

        val send = sendIntent()
        assertFalse(send.hasExtra(Intent.EXTRA_TEXT))
        assertEquals("The mother of the year.", send.getStringExtra(Intent.EXTRA_SUBJECT))
    }

    private fun share(
        items: List<DownloadedMedia>,
        includeCaption: Boolean,
        options: ShareCaptionOptions,
    ) {
        openChooser(activity, StubShareIntentFactory, items, includeCaption, options)
    }

    private fun sendIntent(): Intent {
        val chooser = shadowOf(activity).nextStartedActivity
        return chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            ?: error("the chooser carries no send intent")
    }

    private fun media(
        sourceUrl: String,
        title: String = "The mother of the year.",
        description: String = "Watch until the end.",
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

    private object StubShareIntentFactory : MediaShareIntentFactory {
        override fun create(
            items: List<DownloadedMedia>,
            includeCaption: Boolean,
        ): Intent = Intent(Intent.ACTION_SEND)
    }
}
