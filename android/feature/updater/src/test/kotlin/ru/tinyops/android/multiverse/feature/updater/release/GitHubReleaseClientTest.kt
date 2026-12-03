package ru.tinyops.android.multiverse.feature.updater.release

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.feature.updater.UpdateError
import java.time.Instant

class GitHubReleaseClientTest {
    private val servers = mutableListOf<MockWebServer>()

    @After
    fun tearDown() {
        servers.forEach { it.close() }
    }

    @Test
    fun `parses releases and returns the etag`() =
        runTest {
            val server = startServer()
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("ETag", "\"feed-1\"")
                    .body(FEED)
                    .build(),
            )
            val client = client(server)

            val feed = client.fetch()

            assertFalse(feed.notModified)
            assertEquals("\"feed-1\"", feed.etag)
            assertEquals(2, feed.releases.size)
            val first = feed.releases[0]
            assertEquals("0.17.0", first.tagName)
            assertEquals("Release 0.17.0", first.title)
            assertEquals("notes", first.body)
            assertFalse(first.draft)
            assertFalse(first.prerelease)
            assertEquals(Instant.parse("2026-11-02T09:30:00Z"), first.publishedAt)
            assertEquals("multiverse-android-0.17.0-arm64-v8a.apk", first.assets[0].name)
            assertEquals("https://example.test/apk", first.assets[0].url)
            assertEquals(2048L, first.assets[0].sizeBytes)
            assertTrue(feed.releases[1].prerelease)
            assertTrue(feed.releases[1].draft)
        }

    @Test
    fun `sends the github accept header`() =
        runTest {
            val server = startServer()
            server.enqueue(MockResponse.Builder().code(200).body("[]").build())
            val client = client(server)

            client.fetch()

            val request = server.takeRequest()
            assertEquals("application/vnd.github+json", request.headers["Accept"])
            assertNull(request.headers["If-None-Match"])
            assertEquals("/releases?per_page=20", request.url.encodedPath + "?" + request.url.query)
        }

    @Test
    fun `sends if none match and treats 304 as unchanged`() =
        runTest {
            val server = startServer()
            server.enqueue(MockResponse.Builder().code(304).build())
            val client = client(server)

            val feed = client.fetch(ifNoneMatch = "\"feed-1\"")

            assertTrue(feed.notModified)
            assertTrue(feed.releases.isEmpty())
            assertEquals("\"feed-1\"", feed.etag)
            assertEquals("\"feed-1\"", server.takeRequest().headers["If-None-Match"])
        }

    @Test
    fun `maps rate limit responses`() {
        val server = startServer()
        server.enqueue(
            MockResponse.Builder()
                .code(403)
                .addHeader("X-RateLimit-Reset", "1800000000")
                .body("""{"message":"API rate limit exceeded"}""")
                .build(),
        )
        val client = client(server)

        val error = assertThrows(UpdateError.RateLimited::class.java) { runBlocking { client.fetch() } }

        assertEquals(Instant.ofEpochSecond(1_800_000_000), error.resetAt)
    }

    @Test
    fun `maps unexpected status codes`() {
        val server = startServer()
        server.enqueue(MockResponse.Builder().code(500).body("").build())
        val client = client(server)

        val error = assertThrows(UpdateError.Server::class.java) { runBlocking { client.fetch() } }

        assertEquals(500, error.statusCode)
    }

    @Test
    fun `rejects malformed json`() {
        val server = startServer()
        server.enqueue(MockResponse.Builder().code(200).body("{not json").build())
        val client = client(server)

        assertThrows(UpdateError.InvalidResponse::class.java) { runBlocking { client.fetch() } }
    }

    @Test
    fun `rejects a non array payload`() {
        val server = startServer()
        server.enqueue(MockResponse.Builder().code(200).body("""{"message":"nope"}""").build())
        val client = client(server)

        assertThrows(UpdateError.InvalidResponse::class.java) { runBlocking { client.fetch() } }
    }

    private fun startServer(): MockWebServer =
        MockWebServer().also {
            it.start()
            servers += it
        }

    private fun client(server: MockWebServer): GitHubReleaseClient =
        GitHubReleaseClient(
            httpClient = OkHttpClient(),
            releasesUrl = server.url("/releases?per_page=20").toString(),
        )

    private companion object {
        val FEED =
            """
            [
              {
                "tag_name": "0.17.0",
                "name": "Release 0.17.0",
                "body": "notes",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-11-02T09:30:00Z",
                "assets": [
                  {
                    "name": "multiverse-android-0.17.0-arm64-v8a.apk",
                    "browser_download_url": "https://example.test/apk",
                    "size": 2048
                  }
                ]
              },
              {
                "tag_name": "0.18.0-beta.1",
                "name": "Beta",
                "body": "",
                "draft": true,
                "prerelease": true,
                "published_at": "2026-11-03T09:30:00Z",
                "assets": []
              }
            ]
            """.trimIndent()
    }
}
