package ru.tinyops.android.multiverse.feature.downloader.threadsurl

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
import java.io.IOException

class ThreadsUrlCanonicalizerTest {
    private lateinit var server: MockWebServer
    private lateinit var canonicalizer: ThreadsUrlCanonicalizer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val client =
            OkHttpClient.Builder()
                .followRedirects(false)
                .followSslRedirects(false)
                .proxy(server.proxyAddress)
                .build()
        canonicalizer = ThreadsUrlCanonicalizer(OkHttpThreadsHttpTransport(client))
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun `follows a share redirect to the post url`() =
        runTest {
            redirect("/@user/post/ABC123?xmt=tok&slof=1")

            val result = canonicalizer.resolve(SHARE_URL)

            assertEquals("https://www.threads.com/@user/post/ABC123?xmt=tok", result)
            assertEquals(1, server.requestCount)
            val request = server.takeRequest()
            assertEquals("/share/_1-9exY8p/", request.url.encodedPath)
            assertTrue(request.headers["User-Agent"].orEmpty().startsWith("Mozilla/5.0"))
        }

    @Test
    fun `takes the post url from the middle of a redirect chain`() =
        runTest {
            redirect("/@user/post/ABC123?xmt=tok&slof=1")
            ok()

            val result = canonicalizer.resolve(SHARE_URL)

            assertEquals("https://www.threads.com/@user/post/ABC123?xmt=tok", result)
            assertEquals(1, server.requestCount)
        }

    @Test
    fun `converts a root redirect with injected media ids`() =
        runTest {
            redirect("/?injected_media_ids=%5B%223954841119435301839%22%5D")

            val result = canonicalizer.resolve(SHARE_URL)

            assertEquals("https://www.threads.com/t/DbiawtjDKPP", result)
            assertEquals(1, server.requestCount)
        }

    @Test
    fun `maps an error page to content unavailable`() =
        runTest {
            redirect("/?error=invalid_post")
            ok()

            val error = runCatching { canonicalizer.resolve(SHARE_URL) }.exceptionOrNull()

            assertTrue(error is DownloadError.ContentUnavailable)
            assertEquals(2, server.requestCount)
        }

    @Test
    fun `reports an unsupported platform when the chain leads nowhere`() =
        runTest {
            redirect("/")
            ok()

            val error = runCatching { canonicalizer.resolve(SHARE_URL) }.exceptionOrNull()

            assertTrue(error is DownloadError.UnsupportedPlatform)
            assertTrue(error?.message.orEmpty().contains("share link resolved to"))
            assertEquals(2, server.requestCount)
        }

    @Test
    fun `stops after too many redirects`() =
        runTest {
            repeat(ThreadsUrl.MAX_REDIRECTS + 2) { redirect("/share/_1-9exY8p/") }

            val error = runCatching { canonicalizer.resolve(SHARE_URL) }.exceptionOrNull()

            assertTrue(error is DownloadError.DownloadFailed)
            assertTrue(server.requestCount <= ThreadsUrl.MAX_REDIRECTS + 1)
        }

    @Test
    fun `skips the network for an already canonical url`() =
        runTest {
            val offline = ThreadsUrlCanonicalizer(transport = failingTransport())

            val result = offline.resolve("https://www.threads.com/@user/post/ABC123")

            assertEquals("https://www.threads.com/@user/post/ABC123", result)
        }

    @Test
    fun `rejects a non threads url without a request`() =
        runTest {
            val offline = ThreadsUrlCanonicalizer(transport = failingTransport())

            val error = runCatching { offline.resolve("https://instagram.com/p/ABC123") }.exceptionOrNull()

            assertTrue(error is DownloadError.UnsupportedPlatform)
        }

    @Test
    fun `maps transport failures to download failed`() =
        runTest {
            val failing = ThreadsUrlCanonicalizer(ThreadsHttpTransport { _, _ -> throw IOException("boom") })

            val error = runCatching { failing.resolve(SHARE_URL) }.exceptionOrNull()

            assertTrue(error is DownloadError.DownloadFailed)
        }

    @Test
    fun `maps http 429 to rate limited`() =
        runTest {
            server.enqueue(MockResponse.Builder().code(429).body("").build())

            val error = runCatching { canonicalizer.resolve(SHARE_URL) }.exceptionOrNull()

            assertTrue(error is DownloadError.RateLimited)
            assertTrue(error?.message.orEmpty().contains("429"))
        }

    @Test
    fun `maps http 500 to download failed`() =
        runTest {
            server.enqueue(MockResponse.Builder().code(500).body("").build())

            val error = runCatching { canonicalizer.resolve(SHARE_URL) }.exceptionOrNull()

            assertTrue(error is DownloadError.DownloadFailed)
            assertTrue(error?.message.orEmpty().contains("500"))
        }

    private fun redirect(location: String) {
        server.enqueue(
            MockResponse.Builder()
                .code(302)
                .addHeader("Location", location)
                .build(),
        )
    }

    private fun ok() {
        server.enqueue(MockResponse.Builder().code(200).body("").build())
    }

    private fun failingTransport(): ThreadsHttpTransport = ThreadsHttpTransport { _, _ -> error("unexpected request") }

    private companion object {
        const val SHARE_URL = "http://www.threads.com/share/_1-9exY8p/"
    }
}
