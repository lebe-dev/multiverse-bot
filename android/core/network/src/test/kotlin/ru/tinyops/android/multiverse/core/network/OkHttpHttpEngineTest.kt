package ru.tinyops.android.multiverse.core.network

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.nio.file.Files

class OkHttpHttpEngineTest {
    private lateinit var server: MockWebServer
    private lateinit var engine: HttpEngine

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        engine = OkHttpHttpEngine()
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun `get returns status body and headers`() =
        runTest {
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("X-Test", "yes")
                    .body("hello")
                    .build(),
            )

            val response = engine.execute(HttpRequest(server.url("/page").toString()))

            assertEquals(200, response.statusCode)
            assertEquals("hello", response.bodyText())
            assertEquals("yes", response.header("x-test"))
            assertTrue(response.isSuccessful)
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/page", request.url.encodedPath)
            assertTrue(request.headers["User-Agent"].orEmpty().startsWith("Mozilla/5.0"))
        }

    @Test
    fun `post form sends encoded fields`() =
        runTest {
            server.enqueue(MockResponse.Builder().code(200).body("ok").build())

            engine.execute(
                HttpRequest(
                    url = server.url("/api").toString(),
                    method = "POST",
                    body =
                        HttpRequestBody.Form(
                            mapOf(
                                "q" to "https://www.threads.com/t/ABC",
                                "lang" to "en",
                            ),
                        ),
                ),
            )

            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("q=https%3A%2F%2Fwww.threads.com%2Ft%2FABC&lang=en", request.body?.utf8().orEmpty())
            assertEquals(
                "application/x-www-form-urlencoded; charset=UTF-8",
                request.headers["Content-Type"],
            )
        }

    @Test
    fun `explicit user agent wins over the default`() =
        runTest {
            server.enqueue(MockResponse.Builder().code(200).body("").build())

            engine.execute(
                HttpRequest(
                    url = server.url("/").toString(),
                    headers = mapOf("User-Agent" to "custom-agent"),
                ),
            )

            assertEquals("custom-agent", server.takeRequest().headers["User-Agent"])
        }

    @Test
    fun `download streams the body to a file`() =
        runTest {
            server.enqueue(MockResponse.Builder().code(200).body("video-bytes").build())
            val directory = Files.createTempDirectory("http-engine-test").toFile()
            try {
                val target = directory.resolve("video.mp4")

                val size = engine.download(HttpRequest(server.url("/video.mp4").toString()), target)

                assertEquals("video-bytes", target.readText())
                assertEquals(target.length(), size)
            } finally {
                directory.deleteRecursively()
            }
        }

    @Test
    fun `download rejects a non successful status`() =
        runTest {
            server.enqueue(MockResponse.Builder().code(404).body("missing").build())
            val directory = Files.createTempDirectory("http-engine-test").toFile()
            try {
                val target = directory.resolve("video.mp4")

                val error =
                    runCatching {
                        engine.download(HttpRequest(server.url("/video.mp4").toString()), target)
                    }.exceptionOrNull()

                assertTrue(error is IOException)
            } finally {
                directory.deleteRecursively()
            }
        }

    @Test
    fun `factory falls back to okhttp without an android context`() {
        val engine = HttpEngines.create(context = null, browserUserAgent = "browser")

        assertTrue(engine is OkHttpHttpEngine)
        assertEquals(HttpEngines.MOBILE_USER_AGENT, engine.userAgent)
    }

    @Test
    fun `factory uses okhttp when no browser user agent is requested`() {
        val engine = HttpEngines.create(context = null)

        assertTrue(engine is OkHttpHttpEngine)
    }
}
