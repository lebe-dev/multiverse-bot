package ru.tinyops.android.multiverse.feature.downloader.cobalt

import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import java.io.File

class CobaltDownloaderTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val servers = mutableListOf<MockWebServer>()

    @After
    fun tearDown() {
        servers.forEach { it.close() }
    }

    @Test
    fun `supports instagram twitter and reddit`() {
        val downloader = CobaltDownloader(apiUrl = "http://localhost:1")

        assertTrue(downloader.supports(Platform.INSTAGRAM))
        assertTrue(downloader.supports(Platform.TWITTER))
        assertTrue(downloader.supports(Platform.REDDIT))
    }

    @Test
    fun `tunnel video keeps the mp4 extension`() =
        runTest {
            val content = "fake video bytes"
            val downloader = apiDownloader(content) { base -> tunnel(base, "instagram_DbKTeD9PKTz.mp4") }

            val result = downloader.download("https://www.instagram.com/reel/DbKTeD9PKTz/")

            assertEquals(1, result.items.size)
            assertEquals(MediaType.VIDEO, result.items[0].type)
            assertTrue(result.items[0].filePath.endsWith(".mp4"))
            assertEquals(content.length.toLong(), result.items[0].size)
            assertEquals(content, File(result.items[0].filePath).readText())
        }

    @Test
    fun `tunnel photo keeps the jpg extension`() =
        runTest {
            val downloader = apiDownloader { base -> tunnel(base, "instagram_DbKTeD9PKTz.jpg") }

            val result = downloader.download("https://www.instagram.com/p/DbKTeD9PKTz/")

            assertEquals(MediaType.PHOTO, result.items[0].type)
            assertTrue(result.items[0].filePath.endsWith(".jpg"))
        }

    @Test
    fun `stream status still downloads a video`() =
        runTest {
            val downloader = apiDownloader { base -> """{"status":"stream","url":"$base/stream?id=abc"}""" }

            val result = downloader.download("https://www.instagram.com/reel/x/")

            assertEquals(MediaType.VIDEO, result.items[0].type)
        }

    @Test
    fun `local processing status maps to download failed`() =
        runTest {
            val downloader =
                apiDownloader { _ ->
                    """{"status":"local-processing","type":"remux","tunnel":["/tunnel?id=1","/tunnel?id=2"]}"""
                }

            val error = runCatching { downloader.download("https://www.instagram.com/reel/x/") }.exceptionOrNull()

            assertTrue(error is DownloadError.DownloadFailed)
        }

    @Test
    fun `picker keeps carousel items in order`() =
        runTest {
            val downloader =
                apiDownloader { base ->
                    val items = (0 until 20).joinToString(",") { """{"type":"photo","url":"$base/photo/$it"}""" }
                    """{"status":"picker","picker":[$items]}"""
                }

            val result = downloader.download("https://www.instagram.com/p/DbKTeD9PKTz/")

            assertEquals(20, result.items.size)
            result.items.forEachIndexed { index, item ->
                assertEquals(MediaType.PHOTO, item.type)
                assertTrue(item.url.endsWith("/photo/$index"))
            }
        }

    @Test
    fun `picker caps long sets`() =
        runTest {
            val downloader =
                apiDownloader { base ->
                    val items = (0 until 25).joinToString(",") { """{"type":"photo","url":"$base/photo/$it"}""" }
                    """{"status":"picker","picker":[$items]}"""
                }

            val result = downloader.download("https://www.instagram.com/p/DbKTeD9PKTz/")

            assertEquals(20, result.items.size)
        }

    @Test
    fun `api error maps to download failed`() =
        runTest {
            val downloader = apiDownloader { _ -> """{"status":"error","error":{"code":"error.api.link.invalid"}}""" }

            val error = runCatching { downloader.download("https://www.instagram.com/reel/x/") }.exceptionOrNull()

            assertTrue(error is DownloadError.DownloadFailed)
            assertTrue(error?.message.orEmpty().contains("error.api.link.invalid"))
        }

    @Test
    fun `media kind is derived from the filename`() {
        assertEquals(MediaType.VIDEO to ".mp4", mediaKindFromFilename("instagram_x.mp4"))
        assertEquals(MediaType.VIDEO to ".webm", mediaKindFromFilename("instagram_x.webm"))
        assertEquals(MediaType.PHOTO to ".jpg", mediaKindFromFilename("instagram_x.jpg"))
        assertEquals(MediaType.PHOTO to ".jpeg", mediaKindFromFilename("instagram_x.JPEG"))
        assertEquals(MediaType.PHOTO to ".webp", mediaKindFromFilename("instagram_x.webp"))
        assertEquals(MediaType.VIDEO to ".mp4", mediaKindFromFilename(""))
        assertEquals(MediaType.VIDEO to ".mp4", mediaKindFromFilename("noext"))
    }

    private fun tunnel(
        base: String,
        filename: String,
    ): String = """{"status":"tunnel","url":"$base/tunnel?id=abc","filename":"$filename"}"""

    private fun apiDownloader(
        body: String = "fake jpeg bytes",
        response: (String) -> String,
    ): CobaltDownloader {
        lateinit var base: String
        lateinit var server: MockWebServer
        server =
            startServer { request ->
                if (request.method == "POST") {
                    MockResponse.Builder().code(200).body(response(base)).build()
                } else {
                    MockResponse.Builder().code(200).body(body).build()
                }
            }
        base = server.url("/").toString().trimEnd('/')
        return CobaltDownloader(
            apiUrl = server.url("/").toString(),
            client = OkHttpClient(),
            tempDirectoryFactory = { File(temporaryFolder.root, "cobalt").apply { mkdirs() } },
        )
    }

    private fun startServer(handler: (RecordedRequest) -> MockResponse): MockWebServer {
        val server = MockWebServer()
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = handler(request)
            }
        server.start()
        servers += server
        return server
    }
}
