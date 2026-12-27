package ru.tinyops.android.multiverse.feature.downloader.threads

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
import ru.tinyops.android.multiverse.core.domain.MediaItem
import ru.tinyops.android.multiverse.core.domain.MediaResult
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.network.HttpEngine
import ru.tinyops.android.multiverse.core.network.OkHttpHttpEngine
import ru.tinyops.android.multiverse.feature.downloader.threadsurl.OkHttpThreadsHttpTransport
import ru.tinyops.android.multiverse.feature.downloader.threadsurl.ThreadsUrlCanonicalizer
import java.io.File
import java.nio.file.Files

class ThreadsDirectDownloaderTest {
    private lateinit var server: MockWebServer
    private lateinit var workDir: File
    private lateinit var downloader: ThreadsDirectDownloader

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val client = OkHttpClient.Builder().proxy(server.proxyAddress).build()
        val engine: HttpEngine = OkHttpHttpEngine(client)
        val redirectClient =
            OkHttpClient.Builder()
                .proxy(server.proxyAddress)
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        workDir = Files.createTempDirectory("threads-direct-test").toFile()
        downloader =
            ThreadsDirectDownloader(
                engine = engine,
                workDir = workDir,
                canonicalizer = ThreadsUrlCanonicalizer(OkHttpThreadsHttpTransport(redirectClient)),
                baseUrl = server.url("/").toString().trimEnd('/'),
            )
    }

    @After
    fun tearDown() {
        server.close()
        workDir.deleteRecursively()
    }

    @Test
    fun `downloads the preferred video rendition`() =
        runTest {
            server.enqueue(ok(page(videoPost(server.url("/sd.mp4").toString(), server.url("/hd.mp4").toString()))))
            server.enqueue(ok("video-bytes"))

            val result = downloader.downloadMedia("https://www.threads.com/t/DbiawtjDKPP")

            assertEquals(Platform.THREADS, result.platform)
            assertEquals("hello", result.title)
            assertEquals(1, result.items.size)
            val item = result.items.first()
            assertEquals(MediaType.VIDEO, item.type)
            assertEquals("video/mp4", item.mimeType)
            assertEquals("video-bytes", File(item.filePath).readText())
            assertEquals("video-bytes".length.toLong(), item.size)
            val pageRequest = server.takeRequest()
            assertTrue(pageRequest.headers["User-Agent"].orEmpty().startsWith("Mozilla/5.0"))
            assertEquals("navigate", pageRequest.headers["Sec-Fetch-Mode"])
        }

    @Test
    fun `downloads every carousel item`() =
        runTest {
            val carousel =
                """
                {"code":"XYZ","media_type":8,"carousel_media":[
                  {"media_type":2,"video_versions":[{"url":"${server.url("/v1.mp4")}"}]},
                  {"media_type":1,"image_versions2":{"candidates":[
                    {"url":"${server.url("/small.jpg")}","width":100,"height":100},
                    {"url":"${server.url("/big.jpg")}","width":1080,"height":1350}]}},
                  {"media_type":2,"video_versions":[{"url":"${server.url("/v2.mp4")}"}]}
                ],"caption":{"text":"carousel"},"user":{"username":"bob"}}
                """.trimIndent()
            server.enqueue(ok(page(carousel)))
            server.enqueue(ok("first"))
            server.enqueue(ok("photo"))
            server.enqueue(ok("second"))

            val result = downloader.downloadMedia("https://www.threads.com/t/XYZ")

            assertEquals(3, result.items.size)
            assertEquals(listOf(MediaType.VIDEO, MediaType.PHOTO, MediaType.VIDEO), result.items.map { it.type })
            assertEquals("first", File(result.items[0].filePath).readText())
            assertEquals("photo", File(result.items[1].filePath).readText())
            assertEquals("second", File(result.items[2].filePath).readText())
            assertTrue(result.items[1].filePath.endsWith(".jpg"))
        }

    @Test
    fun `downloads a photo post`() =
        runTest {
            val photo =
                """
                {"code":"IMG","media_type":1,"image_versions2":{"candidates":[
                  {"url":"${server.url("/small.jpg")}","width":640,"height":640},
                  {"url":"${server.url("/large.jpg")}","width":1080,"height":1350}
                ]},"caption":{"text":"photo"},"user":{"username":"alice"}}
                """.trimIndent()
            server.enqueue(ok(page(photo)))
            server.enqueue(ok("jpeg"))

            val result = downloader.downloadMedia("https://www.threads.com/t/IMG")

            assertEquals(1, result.items.size)
            assertEquals(MediaType.PHOTO, result.items.first().type)
            assertEquals("jpeg", File(result.items.first().filePath).readText())
            server.takeRequest()
            val downloadRequest = server.takeRequest()
            assertEquals("/large.jpg", downloadRequest.url.encodedPath)
        }

    @Test
    fun `downloads the video a text post attaches and keeps its caption`() =
        runTest {
            val post =
                """
                {"code":"ABC","media_type":19,"caption":{"text":"hello"},"user":{"username":"bob"},
                "text_post_app_info":{"linked_inline_media":{"media_type":2,
                "video_versions":[{"url":"${server.url("/inline.mp4")}"}]}}}
                """.trimIndent()
            server.enqueue(ok("""<html>BarcelonaPostPage "media":$post</html>"""))
            server.enqueue(ok("video-bytes"))

            val result = downloader.downloadMedia("https://www.threads.com/t/ABC")

            assertEquals("hello", result.title)
            assertEquals("video-bytes", File(result.items.first().filePath).readText())
        }

    @Test
    fun `text only post reports no media`() =
        runTest {
            server.enqueue(ok(page("""{"code":"TXT","media_type":19,"caption":{"text":"text"}}""")))
            server.enqueue(ok("<html></html>"))

            val error = runCatching { downloader.downloadMedia("https://www.threads.com/t/TXT") }.exceptionOrNull()

            assertTrue(error is DownloadError.NoMedia)
        }

    @Test
    fun `deleted post reports content unavailable`() =
        runTest {
            server.enqueue(
                MockResponse.Builder()
                    .code(302)
                    .addHeader("Location", "/?error=invalid_post")
                    .build(),
            )
            server.enqueue(ok(""))
            server.enqueue(ok(""))

            val error = runCatching { downloader.downloadMedia("https://www.threads.com/t/GONE") }.exceptionOrNull()

            assertTrue(error is DownloadError.ContentUnavailable)
        }

    @Test
    fun `falls back to the embed page when the SSR payload has no marker`() =
        runTest {
            server.enqueue(ok("<html>no data here</html>"))
            server.enqueue(ok("""<video><source src="${server.url("/embed.mp4")}" type="video/mp4"></video>"""))
            server.enqueue(ok("embedded"))

            val result = downloader.downloadMedia("https://www.threads.com/t/EMBED")

            assertEquals(1, result.items.size)
            assertEquals("embedded", File(result.items.first().filePath).readText())
            server.takeRequest()
            assertEquals("/t/EMBED/embed", server.takeRequest().url.encodedPath)
            assertEquals("/embed.mp4", server.takeRequest().url.encodedPath)
        }

    @Test
    fun `share links are resolved before scraping`() =
        runTest {
            server.enqueue(
                MockResponse.Builder()
                    .code(302)
                    .addHeader("Location", "http://www.threads.com/@bob/post/DbiawtjDKPP?xmt=tok")
                    .build(),
            )
            server.enqueue(ok(page(videoPost("", server.url("/hd.mp4").toString()))))
            server.enqueue(ok("video-bytes"))

            val result = downloader.downloadMedia("http://www.threads.com/share/_1-9exY8p/")

            assertEquals("http://www.threads.com/share/_1-9exY8p/", result.url)
            assertEquals(1, result.items.size)
            server.takeRequest()
            val pageRequest = server.takeRequest()
            assertEquals("/@bob/post/DbiawtjDKPP", pageRequest.url.encodedPath)
            assertEquals("xmt=tok", pageRequest.url.encodedQuery)
        }

    @Test
    fun `delegates to linked downloader when embed wraps a link attachment`() =
        runTest {
            val client = OkHttpClient.Builder().proxy(server.proxyAddress).build()
            val engine: HttpEngine = OkHttpHttpEngine(client)
            val redirectClient =
                OkHttpClient.Builder()
                    .proxy(server.proxyAddress)
                    .followRedirects(false)
                    .followSslRedirects(false)
                    .build()
            var delegatedUrl: String? = null
            val linkedFile = File(workDir, "linked.mp4").apply { writeText("ig-video") }
            val delegating =
                ThreadsDirectDownloader(
                    engine = engine,
                    workDir = workDir,
                    canonicalizer = ThreadsUrlCanonicalizer(OkHttpThreadsHttpTransport(redirectClient)),
                    baseUrl = server.url("/").toString().trimEnd('/'),
                    linkedDownloader = { linkedUrl ->
                        delegatedUrl = linkedUrl
                        MediaResult(
                            items =
                                listOf(
                                    MediaItem(
                                        type = MediaType.VIDEO,
                                        filePath = linkedFile.absolutePath,
                                        size = linkedFile.length(),
                                        mimeType = "video/mp4",
                                    ),
                                ),
                            title = "reel",
                            platform = Platform.INSTAGRAM,
                            url = linkedUrl,
                        )
                    },
                )
            server.enqueue(ok("""<html>BarcelonaPostPage "edges":[]</html>"""))
            val embedLink =
                "https://l.facebook.com/l.php?" +
                    "u=https%3A%2F%2Fwww.instagram.com%2Freel%2FDgupRFghHBg%2F&amp;h=ABC"
            server.enqueue(
                ok(
                    """<div class="LinkAttachmentOuterContainer"><a href="$embedLink">link</a></div>""",
                ),
            )

            val result = delegating.downloadMedia("https://www.threads.com/t/DhYhws2jV1u")

            assertEquals("https://www.instagram.com/reel/DgupRFghHBg/", delegatedUrl)
            assertEquals(Platform.THREADS, result.platform)
            assertEquals("https://www.threads.com/t/DhYhws2jV1u", result.url)
            assertEquals("reel", result.title)
            assertEquals(1, result.items.size)
        }

    @Test
    fun `supports threads only`() {
        assertTrue(downloader.supports(Platform.THREADS))
        assertTrue(!downloader.supports(Platform.INSTAGRAM))
    }

    private fun ok(body: String): MockResponse = MockResponse.Builder().code(200).body(body).build()

    private fun page(post: String): String =
        """<html>BarcelonaPostPage "edges":[{"node":{"thread_items":[{"post":$post}]}}]</html>"""

    private fun videoPost(
        low: String,
        high: String,
    ): String =
        """
        {"code":"ABC","media_type":2,"video_versions":[
          {"type":0,"url":"$low"},
          {"type":101,"url":"$high"}
        ],"caption":{"text":"hello"},"user":{"username":"bob"}}
        """.trimIndent()
}
