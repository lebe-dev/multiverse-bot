package ru.tinyops.android.multiverse.feature.downloader.threads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.MediaType

class ThreadsSsrParserTest {
    @Test
    fun `parses a single video post`() {
        val html =
            """<html>BarcelonaPostPage "edges":[{"node":{"thread_items":[{"post":{"code":"ABC",
              |"media_type":2,"video_versions":[{"type":101,"url":"https://cdn/hd.mp4"},
              |{"type":0,"url":"https://cdn/sd.mp4"}],"caption":{"text":"hello"},
              |"user":{"username":"bob"}}}]}}]</html>
            """.trimMargin()

        val post = ThreadsSsrParser.parsePost(html)

        assertEquals(1, post.sources.size)
        assertEquals("https://cdn/hd.mp4", post.sources.first().url)
        assertEquals(MediaType.VIDEO, post.sources.first().type)
        assertEquals("hello", post.caption)
        assertEquals("bob", post.author)
    }

    @Test
    fun `parses videos and photos of a carousel`() {
        val html =
            """<html>BarcelonaPostPage "edges":[{"node":{"thread_items":[{"post":{"media_type":8,
              |"carousel_media":[{"media_type":2,"video_versions":[{"url":"https://cdn/v1.mp4"}]},
              |{"media_type":1,"image_versions2":{"candidates":[{"url":"https://cdn/a.jpg",
              |"width":100,"height":100},{"url":"https://cdn/b.jpg","width":200,"height":300}]}},
              |{"media_type":2,"video_versions":[{"url":"https://cdn/v2.mp4"}]}]}}]}}]</html>
            """.trimMargin()

        val post = ThreadsSsrParser.parsePost(html)

        assertEquals(3, post.sources.size)
        assertEquals(listOf(MediaType.VIDEO, MediaType.PHOTO, MediaType.VIDEO), post.sources.map { it.type })
        assertEquals("https://cdn/b.jpg", post.sources[1].url)
    }

    @Test
    fun `reports no media for a text post`() {
        val html =
            """<html>BarcelonaPostPage "edges":[{"node":{"thread_items":[{"post":{"media_type":19}}]}}]</html>"""

        val error = runCatching { ThreadsSsrParser.parsePost(html) }.exceptionOrNull()

        assertTrue(error is DownloadError.NoMedia)
    }

    @Test
    fun `reads the permalink post from the prefetched media payload`() {
        val html =
            """<html>BarcelonaPostPage "edges":[] "data":{"media":{"code":"ABC","media_type":19,
              |"caption":{"text":"hello"},"user":{"username":"bob"},
              |"text_post_app_info":{"linked_inline_media":{"media_type":2,
              |"video_versions":[{"url":"https://cdn/inline.mp4"}]}}}}}</html>
            """.trimMargin()

        val post = ThreadsSsrParser.parsePost(html, code = "ABC")

        assertEquals("hello", post.caption)
        assertEquals("bob", post.author)
        assertEquals(1, post.sources.size)
        assertEquals("https://cdn/inline.mp4", post.sources.first().url)
    }

    @Test
    fun `picks the requested post among prefetched payloads`() {
        val html =
            """<html>BarcelonaPostPage "media":{"code":"OTHER","media_type":2,
              |"video_versions":[{"url":"https://cdn/other.mp4"}],"caption":{"text":"other"}}
              |"media":{"code":"ABC","media_type":2,"video_versions":[{"url":"https://cdn/abc.mp4"}],
              |"caption":{"text":"wanted"}}</html>
            """.trimMargin()

        val post = ThreadsSsrParser.parsePost(html, code = "ABC")

        assertEquals("wanted", post.caption)
        assertEquals("https://cdn/abc.mp4", post.sources.first().url)
    }

    @Test
    fun `reads media attached through share info`() {
        val html =
            """<html>BarcelonaPostPage "media":{"code":"ABC","media_type":19,
              |"caption":{"text":"quoted"},"text_post_app_info":{"share_info":
              |{"quoted_post":{"media_type":2,"video_versions":[{"url":"https://cdn/quoted.mp4"}]}}}}
              |</html>
            """.trimMargin()

        val post = ThreadsSsrParser.parsePost(html, code = "ABC")

        assertEquals("https://cdn/quoted.mp4", post.sources.first().url)
    }

    @Test
    fun `reports a failed download when the marker is missing`() {
        val error = runCatching { ThreadsSsrParser.parsePost("<html>no data</html>") }.exceptionOrNull()

        assertTrue(error is DownloadError.DownloadFailed)
    }

    @Test
    fun `parses the embed source tag`() {
        val sources =
            ThreadsSsrParser.parseEmbed(
                """<video><source src="https://cdn/video.mp4?a=1&amp;b=2" type="video/mp4"></video>""",
            )

        assertEquals(1, sources.size)
        assertEquals("https://cdn/video.mp4?a=1&b=2", sources.first().url)
    }

    @Test
    fun `embed page without a source tag fails`() {
        val error = runCatching { ThreadsSsrParser.parseEmbed("<video></video>") }.exceptionOrNull()

        assertTrue(error is DownloadError.DownloadFailed)
    }

    @Test
    fun `parses a linked url from an embed link attachment`() {
        val href =
            "https://l.facebook.com/l.php?" +
                "u=https%3A%2F%2Fwww.instagram.com%2Freel%2FDgupRFghHBg%2F&amp;h=ABC"
        val html =
            """<div class="LinkAttachmentOuterContainer LinkAttachmentOuterContainerWithImage" id="u_0_2_2z">""" +
                """<a target="_blank" href="$href">link</a></div>"""

        assertEquals(
            "https://www.instagram.com/reel/DgupRFghHBg/",
            ThreadsSsrParser.parseEmbedLinkedUrl(html),
        )
    }

    @Test
    fun `parses a direct url from an embed link attachment`() {
        val href = "https://www.instagram.com/reel/DgupRFghHBg/?a=1&amp;b=2"
        val html = """<div class="LinkAttachmentOuterContainer"><a href="$href">link</a></div>"""

        assertEquals(
            "https://www.instagram.com/reel/DgupRFghHBg/?a=1&b=2",
            ThreadsSsrParser.parseEmbedLinkedUrl(html),
        )
    }

    @Test
    fun `rejects non-http redirect targets in embed link attachments`() {
        val href = "https://l.facebook.com/l.php?u=javascript%3Aalert(1)&amp;h=ABC"
        val html = """<div class="LinkAttachmentOuterContainer"><a href="$href">link</a></div>"""

        assertNull(ThreadsSsrParser.parseEmbedLinkedUrl(html))
    }

    @Test
    fun `returns null when embed has no link attachment`() {
        val html = """<div class="Embed"><a href="https://www.threads.com/@user">p</a></div>"""
        assertNull(ThreadsSsrParser.parseEmbedLinkedUrl(html))
    }

    @Test
    fun `finds the matching bracket`() {
        assertEquals(6, ThreadsSsrParser.findMatchingBracket("[1,2,3]", 0))
        assertEquals(10, ThreadsSsrParser.findMatchingBracket("[1,[2,3],4]", 0))
        assertEquals(10, ThreadsSsrParser.findMatchingBracket("""["a]b","c"]""", 0))
        assertEquals(7, ThreadsSsrParser.findMatchingBracket("""["a\"b"]""", 0))
        assertEquals(8, ThreadsSsrParser.findMatchingBracket("""{"k":"v"}""", 0))
        assertNull(ThreadsSsrParser.findMatchingBracket("[1,2", 0))
        assertNull(ThreadsSsrParser.findMatchingBracket("nope", 0))
    }
}
