package ru.tinyops.android.multiverse.feature.downloader.giphy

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

class GiphyDownloaderTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val servers = mutableListOf<MockWebServer>()

    @After
    fun tearDown() {
        servers.forEach { it.close() }
    }

    @Test
    fun `extracts ids from every supported url form`() {
        val id = "GK7dGndK4kyOozR9Xk"
        val cases =
            mapOf(
                "https://giphy.com/gifs/RespectiveCollective-dance-ai-kitty-GK7dGndK4kyOozR9Xk" to id,
                "https://giphy.com/gifs/$id" to id,
                "https://www.giphy.com/gifs/cat-$id/fullscreen" to id,
                "https://giphy.com/stickers/cat-$id?utm_source=x" to id,
                "https://giphy.com/embed/$id" to id,
                "https://media.giphy.com/media/$id/giphy.gif" to id,
                "https://media3.giphy.com/media/v1.Y2lkPTc5MGI3NjEx/$id/giphy.webp" to id,
                "https://i.giphy.com/$id.webp" to id,
                "https://i.giphy.com/media/$id/giphy.mp4" to id,
                "https://giphy.com/" to null,
                "https://giphy.com/explore/cats" to null,
                "https://example.com/gifs/cat-$id" to null,
                "https://notgiphy.com/gifs/cat-$id" to null,
            )

        for ((url, expected) in cases) {
            assertEquals("id for $url", expected, GiphyUrl.extractId(url))
        }
    }

    @Test
    fun `prefers the mp4 rendition`() =
        runTest {
            val server =
                startServer { request ->
                    if (request.url.encodedPath == "/media/GK7dGndK4kyOozR9Xk/giphy.mp4") {
                        MockResponse.Builder().code(200).body("mp4-data").build()
                    } else {
                        MockResponse.Builder().code(404).body("").build()
                    }
                }
            val downloader = downloader(server)

            val result =
                downloader.download(
                    "https://giphy.com/gifs/RespectiveCollective-dance-ai-kitty-GK7dGndK4kyOozR9Xk",
                )

            assertEquals(1, result.items.size)
            assertEquals(MediaType.ANIMATION, result.items[0].type)
            assertTrue(result.items[0].filePath.endsWith(".mp4"))
            assertEquals("mp4-data".length.toLong(), result.items[0].size)
        }

    @Test
    fun `falls back to the gif rendition`() =
        runTest {
            val server =
                startServer { request ->
                    if (request.url.encodedPath == "/media/abc123/giphy.gif") {
                        MockResponse.Builder().code(200).body("GIF89a").build()
                    } else {
                        MockResponse.Builder().code(404).body("").build()
                    }
                }
            val downloader = downloader(server)

            val result = downloader.download("https://giphy.com/stickers/x-abc123")

            assertTrue(result.items[0].filePath.endsWith(".gif"))
        }

    @Test
    fun `not found maps to download failed`() =
        runTest {
            val server = startServer { MockResponse.Builder().code(404).body("").build() }
            val downloader = downloader(server)

            val error = runCatching { downloader.download("https://giphy.com/gifs/abc123") }.exceptionOrNull()

            assertTrue(error is DownloadError.DownloadFailed)
        }

    @Test
    fun `invalid url wraps the invalid url exception`() =
        runTest {
            val downloader = GiphyDownloader()

            val error = runCatching { downloader.download("https://giphy.com/") }.exceptionOrNull()

            assertTrue(error is DownloadError.DownloadFailed)
            assertTrue(error?.causeChain()?.any { it is InvalidGiphyUrlException } == true)
        }

    @Test
    fun `follows gph is short links`() =
        runTest {
            lateinit var server: MockWebServer
            server =
                startServer { request ->
                    when (request.url.encodedPath) {
                        "/short" ->
                            MockResponse.Builder()
                                .code(302)
                                .setHeader("Location", "https://giphy.com/gifs/cat-GK7dGndK4kyOozR9Xk")
                                .build()
                        "/media/GK7dGndK4kyOozR9Xk/giphy.mp4" ->
                            MockResponse.Builder().code(200).body("mp4-data").build()
                        else -> MockResponse.Builder().code(404).body("").build()
                    }
                }

            val client =
                OkHttpClient.Builder()
                    .addInterceptor { chain ->
                        val request = chain.request()
                        val rewritten =
                            if (request.url.host == "gph.is") {
                                request.newBuilder().url(server.url("/short")).build()
                            } else {
                                request
                            }
                        chain.proceed(rewritten)
                    }.build()

            val result = downloader(server, client).download("https://gph.is/abc")

            assertEquals(MediaType.ANIMATION, result.items[0].type)
        }

    private fun downloader(
        server: MockWebServer,
        client: OkHttpClient = OkHttpClient(),
    ): GiphyDownloader =
        GiphyDownloader(
            client = client,
            mediaBaseUrl = server.url("/media").toString(),
            userAgent = "test-ua",
            tempDirectoryFactory = { File(temporaryFolder.root, "giphy").apply { mkdirs() } },
        )

    private fun Throwable.causeChain(): Sequence<Throwable> = generateSequence(this) { it.cause }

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
