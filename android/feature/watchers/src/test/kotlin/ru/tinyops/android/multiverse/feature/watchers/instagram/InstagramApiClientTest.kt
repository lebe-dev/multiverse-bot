package ru.tinyops.android.multiverse.feature.watchers.instagram

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.tinyops.android.multiverse.core.network.OkHttpHttpEngine
import ru.tinyops.android.multiverse.feature.watchers.FakeCookieMaterializer
import java.io.IOException

class InstagramApiClientTest {
    @Rule
    @JvmField
    val temporaryFolder = TemporaryFolder()

    private val servers = mutableListOf<MockWebServer>()

    @After
    fun tearDown() {
        servers.forEach { it.close() }
    }

    @Test
    fun `enrich returns the reshare author`() =
        runTest {
            val server = startServer()
            enqueueProfile(server, "12345")
            enqueueReels(server, "999_12345", "999", "orig_user", "888_55555")
            val client = client(server, cookieFile())

            val reshare = client.enrich("testuser", "999")

            assertEquals("orig_user", reshare?.username)
            assertEquals("888_55555", reshare?.storyId)
        }

    @Test
    fun `enrich returns null when the story has no reshare`() =
        runTest {
            val server = startServer()
            enqueueProfile(server, "12345")
            enqueueReels(server, "999_12345", "999", null, null)
            val client = client(server, cookieFile())

            assertNull(client.enrich("testuser", "999"))
        }

    @Test
    fun `user id lookup is cached`() =
        runTest {
            val server = startServer()
            enqueueProfile(server, "12345")
            enqueueReels(server, "999_12345", "999", "orig_user", "888_55555")
            enqueueReels(server, "999_12345", "999", "orig_user", "888_55555")
            val client = client(server, cookieFile())

            client.enrich("testuser", "999")
            client.enrich("testuser", "999")

            val profileRequests = server.requestCount - 2
            assertEquals(1, profileRequests)
        }

    @Test
    fun `cookies are sent to the profile endpoint`() =
        runTest {
            val server = startServer()
            enqueueProfile(server, "12345")
            enqueueReels(server, "999_12345", "999", null, null)
            val client = client(server, cookieFile())

            client.enrich("testuser", "999")

            val request = server.takeRequest()
            assertTrue(request.headers["Cookie"].orEmpty().contains("sessionid=abc123"))
            assertEquals("936619743392459", request.headers["X-IG-App-ID"])
        }

    @Test
    fun `api failures propagate`() =
        runTest {
            val server = startServer()
            server.enqueue(MockResponse.Builder().code(500).build())
            val client = client(server, cookieFile())

            assertThrows(IOException::class.java) {
                kotlinx.coroutines.runBlocking { client.enrich("testuser", "999") }
            }
        }

    private fun client(
        server: MockWebServer,
        cookie: java.io.File?,
    ): InstagramApiClient =
        InstagramApiClient(
            engine = OkHttpHttpEngine(OkHttpClient()),
            cookies = FakeCookieMaterializer(cookie),
            baseUrl = server.url("").toString().trimEnd('/'),
        )

    private fun cookieFile(): java.io.File {
        val file = temporaryFolder.newFile("cookies.txt")
        file.writeText(".instagram.com\tTRUE\t/\tTRUE\t0\tsessionid\tabc123\n")
        return file
    }

    private fun startServer(): MockWebServer =
        MockWebServer().also {
            it.start()
            servers += it
        }

    private fun enqueueProfile(
        server: MockWebServer,
        id: String,
    ) {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body("""{"data":{"user":{"id":"$id"}}}""")
                .build(),
        )
    }

    private fun enqueueReels(
        server: MockWebServer,
        itemId: String,
        pk: String,
        reshareUsername: String?,
        reshareId: String?,
    ) {
        val reshare =
            if (reshareUsername == null) {
                ""
            } else {
                ""","story_reshares":{"reshared_story":{"user":""" +
                    """{"username":"$reshareUsername","pk":55555},"id":"$reshareId"}}"""
            }
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body("""{"reels_media":[{"items":[{"id":"$itemId","pk":"$pk"$reshare}]}]}""")
                .build(),
        )
    }
}
