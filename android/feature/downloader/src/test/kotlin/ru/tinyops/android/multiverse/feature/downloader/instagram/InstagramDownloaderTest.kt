package ru.tinyops.android.multiverse.feature.downloader.instagram

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.network.OkHttpHttpEngine
import java.io.File
import java.nio.file.Files

class InstagramDownloaderTest {
    private lateinit var server: MockWebServer
    private lateinit var workDir: File
    private lateinit var downloader: InstagramDownloader

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val client = OkHttpClient.Builder().proxy(server.proxyAddress).build()
        workDir = Files.createTempDirectory("instagram-test").toFile()
        downloader =
            InstagramDownloader(
                engine = OkHttpHttpEngine(client),
                workDir = workDir,
                baseUrl = server.url("/").toString().trimEnd('/'),
            )
    }

    @After
    fun tearDown() {
        server.close()
        workDir.deleteRecursively()
    }

    @Test
    fun `downloads a photo post`() =
        runTest {
            val media =
                """
                {"if_not_gated_logged_out":{
                  "media_type":1,
                  "caption":{"text":"hello"},
                  "user":{"username":"alice"},
                  "image_versions2":{"candidates":[
                    {"url":"${server.url("/small.jpg")}","width":640,"height":800},
                    {"url":"${server.url("/large.jpg")}","width":1080,"height":1350}]}}}
                """.trimIndent()
            server.enqueue(ok(page(media)))
            server.enqueue(ok("jpeg"))

            val result = downloader.downloadMedia("https://www.instagram.com/p/DgMZMIMiBfB/")

            assertEquals(Platform.INSTAGRAM, result.platform)
            assertEquals("hello", result.title)
            assertEquals(1, result.items.size)
            assertEquals(MediaType.PHOTO, result.items.first().type)
            assertEquals("image/jpeg", result.items.first().mimeType)
            assertEquals("jpeg", File(result.items.first().filePath).readText())
            assertEquals("/p/DgMZMIMiBfB/", server.takeRequest().url.encodedPath)
            assertEquals("/large.jpg", server.takeRequest().url.encodedPath)
        }

    @Test
    fun `downloads a reel from an Instagram share link`() =
        runTest {
            val shareUrl = "http://www.instagram.com/share/K8Ovi7qyV"
            server.enqueue(redirect("/share/reel/AnotherToken/?igsh=abc"))
            server.enqueue(redirect("/reel/ActualShortcode/?igsh=abc"))
            val media =
                """
                {"if_not_gated_logged_out":{
                  "media_type":2,
                  "video_versions":[{"url":"${server.url("/reel.mp4")}"}]}}
                """.trimIndent()
            server.enqueue(ok(page(media)))
            server.enqueue(ok("video"))

            val result = downloader.downloadMedia(shareUrl)

            assertEquals(shareUrl, result.url)
            assertEquals(MediaType.VIDEO, result.items.single().type)
            assertEquals("video", File(result.items.single().filePath).readText())
            assertEquals("/share/K8Ovi7qyV", server.takeRequest().url.encodedPath)
            val intermediate = server.takeRequest().url
            assertEquals("/share/reel/AnotherToken/", intermediate.encodedPath)
            assertEquals("igsh=abc", intermediate.encodedQuery)
            assertEquals("/p/ActualShortcode/", server.takeRequest().url.encodedPath)
        }

    @Test
    fun `an expired share link reports content unavailable`() =
        runTest {
            server.enqueue(MockResponse.Builder().code(404).build())

            val error =
                runCatching { downloader.downloadMedia("http://www.instagram.com/share/Expired/") }.exceptionOrNull()

            assertTrue(error is DownloadError.ContentUnavailable)
            assertEquals(1, server.requestCount)
        }

    @Test
    fun `downloads every carousel slide`() =
        runTest {
            val media =
                """
                {"if_not_gated_logged_out":{
                  "media_type":8,
                  "caption":{"text":"carousel"},
                  "user":{"username":"bob"},
                  "carousel_media":[
                    {"media_type":2,"video_versions":[{"url":"${server.url("/v1.mp4")}"}]},
                    {"media_type":1,"image_versions2":{"candidates":[
                      {"url":"${server.url("/photo.jpg")}","width":1080,"height":1350}]}},
                    {"media_type":2,"video_versions":[{"url":"${server.url("/v2.mp4")}"}]}
                  ]}}
                """.trimIndent()
            server.enqueue(ok(page(media)))
            server.enqueue(ok("first"))
            server.enqueue(ok("photo"))
            server.enqueue(ok("second"))

            val result = downloader.downloadMedia("https://www.instagram.com/p/CAR/")

            assertEquals(3, result.items.size)
            assertEquals(listOf(MediaType.VIDEO, MediaType.PHOTO, MediaType.VIDEO), result.items.map { it.type })
            assertEquals("first", File(result.items[0].filePath).readText())
            assertEquals("photo", File(result.items[1].filePath).readText())
            assertEquals("second", File(result.items[2].filePath).readText())
            assertTrue(result.items[1].filePath.endsWith(".jpg"))
        }

    @Test
    fun `falls back to the captioned embed page`() =
        runTest {
            val context =
                """
                {"gql_data":{"shortcode_media":{
                  "owner":{"username":"bob"},
                  "edge_media_to_caption":{"edges":[{"node":{"text":"embed"}}]},
                  "edge_sidecar_to_children":{"edges":[
                    {"node":{"is_video":false,"display_url":"${server.url("/embed.jpg")}"}}
                  ]}}}}
                """.trimIndent()
            server.enqueue(ok("<html>no payload here</html>"))
            server.enqueue(ok("""<html>"contextJSON":"${context.escape()}"</html>"""))
            server.enqueue(ok("embedded"))

            val result = downloader.downloadMedia("https://www.instagram.com/p/EMBED/")

            assertEquals(1, result.items.size)
            assertEquals("embedded", File(result.items.first().filePath).readText())
            server.takeRequest()
            assertEquals("/p/EMBED/embed/captioned/", server.takeRequest().url.encodedPath)
            assertEquals("/embed.jpg", server.takeRequest().url.encodedPath)
        }

    @Test
    fun `falls back to oEmbed when the page cannot be parsed`() =
        runTest {
            val oembed =
                """
                {"title":"oembed caption","author_name":"alice",
                 "thumbnail_url":"${server.url("/thumb.jpg")}","thumbnail_width":640,"thumbnail_height":800}
                """.trimIndent()
            server.enqueue(ok("<html>no payload here</html>"))
            server.enqueue(ok("<html>still nothing</html>"))
            server.enqueue(ok(oembed))
            server.enqueue(ok("thumb"))

            val result = downloader.downloadMedia("https://www.instagram.com/p/OEM/")

            assertEquals(1, result.items.size)
            assertEquals(MediaType.PHOTO, result.items.first().type)
            assertEquals("thumb", File(result.items.first().filePath).readText())
            assertEquals("oembed caption", result.description)
        }

    @Test
    fun `a deleted post reports content unavailable`() =
        runTest {
            repeat(3) { server.enqueue(MockResponse.Builder().code(404).build()) }

            val error =
                runCatching { downloader.downloadMedia("https://www.instagram.com/p/GONE/") }.exceptionOrNull()

            assertTrue(error is DownloadError.ContentUnavailable)
        }

    @Test
    fun `supports Instagram only`() {
        assertTrue(downloader.supports(Platform.INSTAGRAM))
        assertTrue(!downloader.supports(Platform.THREADS))
    }

    private fun ok(body: String): MockResponse = MockResponse.Builder().code(200).body(body).build()

    private fun redirect(location: String): MockResponse =
        MockResponse.Builder().code(302).addHeader("Location", location).build()

    private fun page(media: String): String =
        """<html><script>{"require":[{"__bbox":{"result":{"data":{"xig_polaris_media":$media}}}}]}</script></html>"""

    private fun String.escape(): String =
        replace("\\", "\\\\")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\"", "\\\"")
}
