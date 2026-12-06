package ru.tinyops.android.multiverse.feature.downloader.lovethreads

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.network.OkHttpHttpEngine
import ru.tinyops.android.multiverse.feature.downloader.threadsurl.ThreadsHttpResponse
import ru.tinyops.android.multiverse.feature.downloader.threadsurl.ThreadsUrlCanonicalizer
import java.io.File
import java.net.URLDecoder
import java.nio.file.Files

class LoveThreadsDownloaderTest {
    private lateinit var server: MockWebServer
    private lateinit var workDir: File
    private lateinit var downloader: LoveThreadsDownloader

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        workDir = Files.createTempDirectory("lovethreads-test").toFile()
        downloader =
            LoveThreadsDownloader(
                engine = OkHttpHttpEngine(),
                workDir = workDir,
                apiUrl = server.url("/api/ajaxSearch").toString(),
            )
    }

    @After
    fun tearDown() {
        server.close()
        workDir.deleteRecursively()
    }

    @Test
    fun `downloads every video of the response`() =
        runTest {
            val first = server.url("/dl/v1.mp4").toString()
            val second = server.url("/dl/v2.mp4").toString()
            val data =
                """<ul><li><a title=\"Download Video\" href=\"$first\">one</a></li>""" +
                    """<li><a title=\"Download Video\" href=\"$second\">two</a></li></ul>"""
            server.enqueue(ok("""{"status":"ok","data":"$data"}"""))
            server.enqueue(ok("first"))
            server.enqueue(ok("second"))

            val result = downloader.downloadMedia("https://www.threads.com/@user/post/ABC123?xmt=tok")

            assertEquals(Platform.THREADS, result.platform)
            assertEquals(2, result.items.size)
            assertEquals("first", File(result.items[0].filePath).readText())
            assertEquals("second", File(result.items[1].filePath).readText())
            val request = server.takeRequest()
            val form = formValues(request)
            assertEquals("POST", request.method)
            assertEquals("/api/ajaxSearch", request.url.encodedPath)
            assertEquals("https://www.threads.com/@user/post/ABC123?xmt=tok", form["q"])
            assertEquals("media", form["t"])
            assertEquals("en", form["lang"])
            assertEquals("https://lovethreads.net", request.headers["Origin"])
            assertEquals("XMLHttpRequest", request.headers["X-Requested-With"])
        }

    @Test
    fun `surfaces the service message when the status is ok`() =
        runTest {
            server.enqueue(ok("""{"status":"ok","mess":"Error: Too many requests"}"""))

            val error =
                runCatching { downloader.downloadMedia("https://www.threads.com/t/ABC123") }.exceptionOrNull()

            assertTrue(error is DownloadError.DownloadFailed)
            assertTrue(error?.message.orEmpty().contains("Error: Too many requests"))
            assertEquals(1, server.requestCount)
        }

    @Test
    fun `private posts are content unavailable`() =
        runTest {
            server.enqueue(
                ok(
                    """{"status":"ok","mess":"Error: Post is private. Please use the """ +
                        """<a href=\"/en/private-threads-downloader\"><b>Download Private Threads</b></a> feature."}""",
                ),
            )

            val error =
                runCatching { downloader.downloadMedia("https://www.threads.com/t/ABC123") }.exceptionOrNull()

            assertTrue(error is DownloadError.ContentUnavailable)
        }

    @Test
    fun `non successful status fails`() =
        runTest {
            server.enqueue(MockResponse.Builder().code(500).body("").build())

            val error =
                runCatching { downloader.downloadMedia("https://www.threads.com/t/ABC123") }.exceptionOrNull()

            assertTrue(error is DownloadError.DownloadFailed)
            assertTrue(error?.message.orEmpty().contains("status 500"))
        }

    @Test
    fun `supports threads only`() {
        assertTrue(downloader.supports(Platform.THREADS))
        assertTrue(!downloader.supports(Platform.YOUTUBE))
    }

    @Test
    fun `falls back to raw share url when canonicalizer hits rate limit`() =
        runTest {
            val videoUrl = server.url("/dl/share.mp4").toString()
            val data = """<ul><li><a title=\"Download Video\" href=\"$videoUrl\">video</a></li></ul>"""
            server.enqueue(ok("""{"status":"ok","data":"$data"}"""))
            server.enqueue(ok("video-bytes"))

            val rateLimitedCanonicalizer =
                ThreadsUrlCanonicalizer(
                    transport = { _, _ -> ThreadsHttpResponse(statusCode = 429, location = null) },
                )
            val shareDownloader =
                LoveThreadsDownloader(
                    engine = OkHttpHttpEngine(),
                    workDir = workDir,
                    canonicalizer = rateLimitedCanonicalizer,
                    apiUrl = server.url("/api/ajaxSearch").toString(),
                )

            val result = shareDownloader.downloadMedia("https://www.threads.com/share/BAeGmFHI3t")

            assertEquals(1, result.items.size)
            assertEquals("video-bytes", File(result.items[0].filePath).readText())
            val form = formValues(server.takeRequest())
            assertEquals("https://www.threads.com/share/BAeGmFHI3t", form["q"])
        }

    private fun ok(body: String): MockResponse = MockResponse.Builder().code(200).body(body).build()

    private fun formValues(request: mockwebserver3.RecordedRequest): Map<String, String> =
        request.body?.utf8().orEmpty()
            .split('&')
            .filter { it.isNotEmpty() }
            .associate { pair ->
                val name = pair.substringBefore('=')
                val value = pair.substringAfter('=', "")
                URLDecoder.decode(name, "UTF-8") to URLDecoder.decode(value, "UTF-8")
            }
}
