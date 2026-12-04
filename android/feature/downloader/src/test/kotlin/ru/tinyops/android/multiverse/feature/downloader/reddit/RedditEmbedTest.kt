package ru.tinyops.android.multiverse.feature.downloader.reddit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.MediaType

class RedditEmbedTest {
    @Test
    fun `picks the largest progressive mp4 within the cap`() {
        val html = videoPage(permutations = listOf(220 to "https://cdn/220.mp4", 720 to "https://cdn/720.mp4"))

        val media = RedditEmbed.parse(html, maxRes = 480)

        val video = (media as ExtractedMedia.Video).video
        assertEquals("https://cdn/220.mp4", video.fallbackUrl)
        assertTrue(video.hlsUrl.isEmpty())
    }

    @Test
    fun `prefers the progressive stream over hls`() {
        val html =
            videoPage(
                permutations = listOf(360 to "https://cdn/360.mp4"),
                hls = "https://v.redd.it/abc/HLSPlaylist.m3u8",
            )

        val video = (RedditEmbed.parse(html) as ExtractedMedia.Video).video

        assertEquals("https://cdn/360.mp4", video.fallbackUrl)
        assertTrue(video.hlsUrl.isEmpty())
    }

    @Test
    fun `falls back to hls when the page has no progressive mp4`() {
        val html = videoPage(permutations = emptyList(), hls = "https://v.redd.it/abc/HLSPlaylist.m3u8")

        val video = (RedditEmbed.parse(html) as ExtractedMedia.Video).video

        assertEquals("https://v.redd.it/abc/HLSPlaylist.m3u8", video.hlsUrl)
        assertTrue(video.fallbackUrl.isEmpty())
    }

    @Test
    fun `uses the smallest rendition when every track exceeds the cap`() {
        val html = videoPage(permutations = listOf(1080 to "https://cdn/1080.mp4"))

        val video = (RedditEmbed.parse(html, maxRes = 720) as ExtractedMedia.Video).video

        assertEquals("https://cdn/1080.mp4", video.fallbackUrl)
    }

    @Test
    fun `decodes the page title and drops the heading markup`() {
        val html =
            videoPage(
                permutations = listOf(360 to "https://cdn/360.mp4"),
                title = "Bears &amp; sticks<br>explained",
            )

        val media = RedditEmbed.parse(html) as ExtractedMedia.Video

        assertEquals("Bears & sticks explained", media.title)
    }

    @Test
    fun `gallery pages map preview urls back to full-size images`() {
        val html =
            buildString {
                appendLine("<h1>Gallery</h1>")
                appendLine(screenView("gallery", "https://www.reddit.com/gallery/abc"))
                appendLine("<ul>")
                appendLine(galleryPage(1, "https://preview.redd.it/title-v0-aaa111.jpg?width=640&amp;auto=webp"))
                appendLine(galleryPage(2, "https://preview.redd.it/title-v0-bbb222.png?width=640"))
                appendLine(galleryPage(1, "https://preview.redd.it/title-v0-aaa111.jpg?width=640"))
                appendLine("</ul>")
            }

        val media = RedditEmbed.parse(html) as ExtractedMedia.Items

        assertEquals(listOf("https://i.redd.it/aaa111.jpg", "https://i.redd.it/bbb222.png"), media.items.map { it.url })
        assertEquals(listOf(MediaType.PHOTO, MediaType.PHOTO), media.items.map { it.type })
        assertEquals("Gallery", media.title)
    }

    @Test
    fun `single image post uses the full-size original`() {
        val html =
            "<h1>Photo</h1>" + screenView("image", "https://i.redd.it/ccc333.jpeg")

        val media = RedditEmbed.parse(html) as ExtractedMedia.Items

        assertEquals("https://i.redd.it/ccc333.jpeg", media.items.single().url)
        assertEquals(".jpeg", media.items.single().ext)
    }

    @Test
    fun `blocked page is an unexpected failure`() {
        val error =
            assertThrows(DownloadError.DownloadFailed::class.java) {
                RedditEmbed.parse("<html><body>You've been blocked by network security.</body></html>")
            }

        assertTrue(error.message.orEmpty().contains("embed"))
    }

    @Test
    fun `text post has no downloadable media`() {
        val html =
            "<h1>Discussion</h1>" + screenView("text", "https://www.reddit.com/r/test/comments/abc")

        assertThrows(DownloadError.NoMedia::class.java) { RedditEmbed.parse(html) }
    }

    @Test
    fun `video post without a player is an unexpected failure`() {
        val html = "<h1>Video</h1>" + screenView("video", "https://v.redd.it/abc")

        assertThrows(DownloadError.DownloadFailed::class.java) { RedditEmbed.parse(html) }
    }

    @Test
    fun `canonical url is read from the crawler page`() {
        val html =
            """<html><head><meta property="og:url" """ +
                """content="https://www.reddit.com/r/test/comments/1abc2de/clip/"></head></html>"""

        val post = RedditEmbed.canonicalRef(html)

        assertEquals("1abc2de", post?.id)
        assertEquals("test", post?.subreddit)
    }

    private fun videoPage(
        permutations: List<Pair<Int, String>>,
        hls: String = "https://v.redd.it/abc/HLSPlaylist.m3u8",
        title: String = "Clip",
    ): String {
        val sources =
            permutations.joinToString(",") { (height, url) ->
                """{&quot;source&quot;:{&quot;dimensions&quot;:{&quot;height&quot;:$height},""" +
                    """&quot;url&quot;:&quot;$url&quot;}}"""
            }
        val packed = "{&quot;playbackMp4s&quot;:{&quot;permutations&quot;:[$sources]}}"
        return buildString {
            appendLine("<html><body>")
            appendLine("<h1>$title</h1>")
            appendLine("""<shreddit-player src="$hls" packaged-media-json="$packed"></shreddit-player>""")
            appendLine(screenView("video", "https://v.redd.it/abc"))
            appendLine("</body></html>")
        }
    }

    private fun screenView(
        type: String,
        url: String,
    ): String =
        """<shreddit-screenview-data data="{&quot;post&quot;:{&quot;url&quot;:&quot;$url&quot;,""" +
            """&quot;type&quot;:&quot;$type&quot;}}"></shreddit-screenview-data>"""

    private fun galleryPage(
        index: Int,
        url: String,
    ): String = """<li slot="page-$index"><faceplate-img src="$url"></faceplate-img></li>"""
}
