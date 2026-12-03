package ru.tinyops.android.multiverse.feature.downloader.savevids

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
import java.io.File

class SaveVidsDownloaderTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val servers = mutableListOf<MockWebServer>()

    @After
    fun tearDown() {
        servers.forEach { it.close() }
    }

    private val resources =
        listOf(
            SaveVidsResource("video", "mp4", "360p", "https://example.com/360.mp4", 5_000_000),
            SaveVidsResource("video", "mp4", "720p", "https://example.com/720.mp4", 20_000_000),
            SaveVidsResource("video", "mp4", "1080p", "https://example.com/1080.mp4", 60_000_000),
            SaveVidsResource("audio", "m4a", "128k", "https://example.com/audio.m4a", 3_000_000),
        )

    @Test
    fun `picks the best video that fits the size limit`() {
        assertEquals("https://example.com/720.mp4", SaveVidsPicker.pickBestVideo(resources, 50_000_000))
    }

    @Test
    fun `picks the best video when there is no limit`() {
        assertEquals("https://example.com/1080.mp4", SaveVidsPicker.pickBestVideo(resources, 0))
    }

    @Test
    fun `returns the smallest video when all exceed the limit`() {
        assertEquals("https://example.com/360.mp4", SaveVidsPicker.pickBestVideo(resources, 1_000_000))
    }

    @Test
    fun `ignores audio resources`() {
        val audioOnly =
            listOf(SaveVidsResource("audio", "m4a", "128k", "https://example.com/audio.m4a", 3_000_000))

        val error = runCatching { SaveVidsPicker.pickBestVideo(audioOnly, 50_000_000) }.exceptionOrNull()

        assertTrue(error is DownloadError.DownloadFailed)
    }

    @Test
    fun `fails on empty resources`() {
        val error = runCatching { SaveVidsPicker.pickBestVideo(emptyList(), 50_000_000) }.exceptionOrNull()

        assertTrue(error is DownloadError.DownloadFailed)
    }

    @Test
    fun `downloads the selected mp4 stream`() =
        runTest {
            lateinit var base: String
            lateinit var server: MockWebServer
            server =
                startServer { request ->
                    if (request.method == "POST") {
                        MockResponse.Builder()
                            .code(200)
                            .body(
                                """{"status":1,"data":{"title":"Demo","resources":[
                                {"type":"video","format":"mp4","quality":"360p","download_url":"$base/360.mp4","size":5000000},
                                {"type":"video","format":"mp4","quality":"1080p","download_url":"$base/1080.mp4","size":60000000}
                            ]}}""",
                            ).build()
                    } else if (request.url.encodedPath == "/1080.mp4") {
                        MockResponse.Builder().code(200).body("MP4-DATA").build()
                    } else {
                        MockResponse.Builder().code(404).body("").build()
                    }
                }
            base = server.url("/").toString().trimEnd('/')

            val downloader =
                SaveVidsDownloader(
                    client = OkHttpClient(),
                    apiUrl = server.url("/").toString(),
                    tempDirectoryFactory = { File(temporaryFolder.root, "savevids").apply { mkdirs() } },
                )

            val result = downloader.download("https://www.youtube.com/watch?v=abc")

            assertEquals("Demo", result.title)
            assertEquals(1, result.items.size)
            assertEquals(MediaType.VIDEO, result.items[0].type)
            assertEquals("MP4-DATA".length.toLong(), result.items[0].size)
            assertEquals("MP4-DATA", File(result.items[0].filePath).readText())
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
