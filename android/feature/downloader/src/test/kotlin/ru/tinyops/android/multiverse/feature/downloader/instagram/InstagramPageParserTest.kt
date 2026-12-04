package ru.tinyops.android.multiverse.feature.downloader.instagram

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.MediaType

class InstagramPageParserTest {
    @Test
    fun `reads a single photo and prefers the largest rendition`() {
        val html =
            page(
                """
                {"__typename":"XIGPolarisMedia","pk":"1","code":"ABC",
                 "if_not_gated_logged_out":{
                   "media_type":1,
                   "caption":{"text":"hello"},
                   "user":{"username":"alice"},
                   "image_versions2":{"candidates":[
                     {"url":"https://cdn.example/small.jpg","width":640,"height":800},
                     {"url":"https://cdn.example/large.jpg","width":1080,"height":1350}]}}}
                """.trimIndent(),
            )

        val post = InstagramPageParser.parse(html)

        assertEquals("hello", post.caption)
        assertEquals("alice", post.author)
        assertEquals(1, post.sources.size)
        assertEquals("https://cdn.example/large.jpg", post.sources.first().url)
        assertEquals(MediaType.PHOTO, post.sources.first().type)
        assertEquals(1080, post.sources.first().width)
    }

    @Test
    fun `reads every carousel item`() {
        val html =
            page(
                """
                {"__typename":"XIGPolarisCarouselMedia","pk":"1","code":"ABC",
                 "if_not_gated_logged_out":{
                   "media_type":8,
                   "caption":{"text":"carousel"},
                   "user":{"username":"bob"},
                   "carousel_media":[
                     {"media_type":2,"video_versions":[
                       {"type":0,"url":"https://cdn.example/sd.mp4","width":640,"height":1136},
                       {"type":101,"url":"https://cdn.example/hd.mp4","width":1080,"height":1920}]},
                     {"media_type":1,"image_versions2":{"candidates":[
                       {"url":"https://cdn.example/photo.jpg","width":1080,"height":1350}]}},
                     {"media_type":2,"video_versions":[{"url":"https://cdn.example/v.mp4"}]}
                   ]}}
                """.trimIndent(),
            )

        val post = InstagramPageParser.parse(html)

        assertEquals(3, post.sources.size)
        assertEquals(listOf(MediaType.VIDEO, MediaType.PHOTO, MediaType.VIDEO), post.sources.map { it.type })
        assertEquals("https://cdn.example/hd.mp4", post.sources[0].url)
        assertEquals("https://cdn.example/photo.jpg", post.sources[1].url)
        assertEquals("https://cdn.example/v.mp4", post.sources[2].url)
    }

    @Test
    fun `reads the captioned embed payload`() {
        val context =
            """
            {"gql_data":{"shortcode_media":{
              "__typename":"GraphSidecar",
              "owner":{"username":"bob"},
              "edge_media_to_caption":{"edges":[{"node":{"text":"embed caption"}}]},
              "edge_sidecar_to_children":{"edges":[
                {"node":{"is_video":false,"display_url":"https://cdn.example/a.jpg",
                         "display_resources":[
                           {"src":"https://cdn.example/a-small.jpg","config_width":640,"config_height":800},
                           {"src":"https://cdn.example/a-large.jpg","config_width":1080,"config_height":1350}]}},
                {"node":{"is_video":true,"video_url":"https://cdn.example/b.mp4",
                         "dimensions":{"width":720,"height":1280}}}
              ]}}}}
            """.trimIndent()
        val html = """<html><script>"contextJSON":"${context.escape()}"</script></html>"""

        val post = InstagramPageParser.parseEmbed(html)

        assertEquals("embed caption", post.caption)
        assertEquals(2, post.sources.size)
        assertEquals("https://cdn.example/a-large.jpg", post.sources[0].url)
        assertEquals("https://cdn.example/b.mp4", post.sources[1].url)
    }

    @Test
    fun `a post without media reports no media`() {
        val html = page("""{"if_not_gated_logged_out":{"media_type":19,"caption":{"text":"text"}}}""")

        val error = runCatching { InstagramPageParser.parse(html) }.exceptionOrNull()

        assertTrue(error is DownloadError.NoMedia)
    }

    @Test
    fun `a gated post reports content unavailable`() {
        val html = page("""{"if_not_gated_logged_out":null,"gating_ruling":{}}""")

        val error = runCatching { InstagramPageParser.parse(html) }.exceptionOrNull()

        assertTrue(error is DownloadError.ContentUnavailable)
    }

    private fun page(media: String): String =
        """<html><script>{"require":[{"__bbox":{"result":{"data":{"xig_polaris_media":$media}}}}]}</script></html>"""

    private fun String.escape(): String =
        replace("\\", "\\\\")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\"", "\\\"")
}
