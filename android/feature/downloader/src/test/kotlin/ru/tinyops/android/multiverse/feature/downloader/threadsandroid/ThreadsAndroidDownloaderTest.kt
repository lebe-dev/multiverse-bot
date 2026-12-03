package ru.tinyops.android.multiverse.feature.downloader.threadsandroid

import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.network.OkHttpHttpEngine
import ru.tinyops.android.multiverse.feature.downloader.threadsurl.ThreadsHttpTransport
import ru.tinyops.android.multiverse.feature.downloader.threadsurl.ThreadsUrlCanonicalizer
import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.nio.file.Files
import java.util.Base64

class ThreadsAndroidDownloaderTest {
    private lateinit var server: MockWebServer
    private lateinit var workDir: File
    private lateinit var cookieDir: File
    private val answers = mutableMapOf<String, String>()
    private val requests = mutableListOf<RecordedRequest>()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requests += request
                    if (request.url.encodedPath.endsWith(".mp4")) {
                        return MockResponse.Builder()
                            .code(200)
                            .body("video:${request.url.encodedPath}")
                            .build()
                    }
                    val key =
                        if (request.method == "POST") {
                            formValues(request)["client_doc_id"] ?: request.url.encodedPath
                        } else {
                            request.url.encodedPath
                        }
                    val answer =
                        answers[key]
                            ?: return MockResponse.Builder()
                                .code(404)
                                .body("""{"message":"We're sorry, but something went wrong.","status":"fail"}""")
                                .build()
                    val expanded = answer.replace("{{CDN}}", server.url("/").toString().trimEnd('/'))
                    return MockResponse.Builder().code(200).body(expanded).build()
                }
            }
        workDir = Files.createTempDirectory("threads-android-test").toFile()
        cookieDir = Files.createTempDirectory("threads-android-cookies").toFile()
    }

    @After
    fun tearDown() {
        server.close()
        workDir.deleteRecursively()
        cookieDir.deleteRecursively()
    }

    @Test
    fun `picks the highest quality video of the post`() =
        runTest {
            answers[FEED_PATH] = THREAD_ANSWER

            val result = downloader().downloadMedia("https://www.threads.com/@bob/post/DbiawtjDKPP?xmt=abc")

            assertEquals(1, result.items.size)
            assertEquals("hello world", result.title)
            assertEquals("video:/high.mp4", File(result.items.first().filePath).readText())
            assertEquals(1, apiRequests().size)
            val request = apiRequests().first()
            assertEquals("GET", request.method)
            assertEquals(FEED_PATH, request.url.encodedPath)
            assertEquals(ThreadsAndroidApi.APP_ID, request.headers["X-IG-App-ID"])
            assertEquals("123", request.headers["IG-U-DS-USER-ID"])
            assertTrue(request.headers["User-Agent"].orEmpty().contains("Android"))
            assertEquals(null, request.headers["Cookie"])
            assertBearer(request.headers["Authorization"].orEmpty(), "123", "123:abc:1")
        }

    @Test
    fun `falls back to media info when the thread has no post`() =
        runTest {
            answers[INFO_PATH] = VIDEO_POST_ANSWER

            val result = downloader().downloadMedia("https://www.threads.com/t/DbiawtjDKPP")

            assertEquals("video:/high.mp4", File(result.items.first().filePath).readText())
            assertEquals(listOf(FEED_PATH, INFO_PATH), apiRequests().map { it.url.encodedPath })
        }

    @Test
    fun `text post takes its attached video`() =
        runTest {
            val attachments =
                mapOf(
                    "quoted attachment" to
                        """"text_post_app_info":{"share_info":{"quoted_attachment_post":
                          |{"pk":"5","media_type":2,"video_versions":[{"width":544,"height":462,
                          |"url":"{{CDN}}/attached.mp4"}]}}}
                        """.trimMargin(),
                    "linked inline media" to
                        """"text_post_app_info":{"linked_inline_media":
                          |{"pk":"5","media_type":2,"video_versions":[{"width":720,"height":1280,
                          |"url":"{{CDN}}/attached.mp4"}]}}
                        """.trimMargin(),
                    "reposted post" to
                        """"text_post_app_info":{"share_info":{"reposted_post":
                          |{"pk":"5","media_type":8,"carousel_media":[{"media_type":2,
                          |"video_versions":[{"url":"{{CDN}}/attached.mp4"}]}]}}}
                        """.trimMargin(),
                    "quoted post" to
                        """"text_post_app_info":{"share_info":{"quoted_post":
                          |{"pk":"5","media_type":2,"video_versions":[{"url":"{{CDN}}/attached.mp4"}]}}}
                        """.trimMargin(),
                )

            for ((name, attachment) in attachments) {
                answers[FEED_PATH] =
                    """{"containing_thread":{"thread_items":[{"post":{
                      |"pk":"$MEDIA_ID","media_type":19,"caption":{"text":"look"},
                      |"user":{"username":"mickie"},$attachment}}]},"status":"ok"}
                    """.trimMargin()

                val result = downloader().downloadMedia("https://www.threads.com/t/DbiawtjDKPP")

                assertEquals(name, "video:/attached.mp4", File(result.items.first().filePath).readText())
                assertEquals(name, "look", result.title)
            }
        }

    @Test
    fun `own video wins over an attachment`() =
        runTest {
            answers[FEED_PATH] =
                """{"containing_thread":{"thread_items":[{"post":{
                  |"pk":"$MEDIA_ID","media_type":2,"video_versions":[{"url":"{{CDN}}/own.mp4"}],
                  |"text_post_app_info":{"share_info":{"quoted_post":{"pk":"5","media_type":2,
                  |"video_versions":[{"url":"{{CDN}}/quoted.mp4"}]}}}}}]},"status":"ok"}
                """.trimMargin()

            val result = downloader().downloadMedia("https://www.threads.com/t/DbiawtjDKPP")

            assertEquals("video:/own.mp4", File(result.items.first().filePath).readText())
        }

    @Test
    fun `carousel takes its first video`() =
        runTest {
            answers[INFO_PATH] =
                """{"items":[{"pk":"$MEDIA_ID","media_type":8,"carousel_media":[
                  |{"media_type":1,"image_versions2":{"candidates":[{"url":"{{CDN}}/a.jpg"}]}},
                  |{"media_type":2,"video_versions":[{"width":720,"height":1280,
                  |"url":"{{CDN}}/carousel.mp4"}]}]}],"status":"ok"}
                """.trimMargin()

            val result = downloader().downloadMedia("https://www.threads.com/t/DbiawtjDKPP")

            assertEquals("video:/carousel.mp4", File(result.items.first().filePath).readText())
        }

    @Test
    fun `photo post reports no media`() =
        runTest {
            answers[INFO_PATH] =
                """{"items":[{"pk":"$MEDIA_ID","media_type":1,
                  |"image_versions2":{"candidates":[{"url":"{{CDN}}/a.jpg"}]}}],"status":"ok"}
                """.trimMargin()

            val error =
                runCatching { downloader().downloadMedia("https://www.threads.com/t/DbiawtjDKPP") }
                    .exceptionOrNull()

            assertTrue(error is DownloadError.NoMedia)
        }

    @Test
    fun `missing post reports content unavailable`() =
        runTest {
            answers[INFO_PATH] = """{"items":[],"num_results":0,"status":"ok"}"""

            val error =
                runCatching { downloader().downloadMedia("https://www.threads.com/t/DbiawtjDKPP") }
                    .exceptionOrNull()

            assertTrue(error is DownloadError.ContentUnavailable)
        }

    @Test
    fun `http failure stays a download failure`() =
        runTest {
            val error =
                runCatching { downloader().downloadMedia("https://www.threads.com/t/DbiawtjDKPP") }
                    .exceptionOrNull()

            assertTrue(error is DownloadError.DownloadFailed)
            assertTrue(error?.message.orEmpty().contains("status 404"))
        }

    @Test
    fun `unavailable media reports content unavailable`() =
        runTest {
            server.dispatcher =
                object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        requests += request
                        return MockResponse.Builder()
                            .code(400)
                            .body("""{"message":"Media not found or unavailable","status":"fail"}""")
                            .build()
                    }
                }

            val error =
                runCatching { downloader().downloadMedia("https://www.threads.com/t/DbiawtjDKPP") }
                    .exceptionOrNull()

            assertTrue(error is DownloadError.ContentUnavailable)
            assertTrue(error?.message.orEmpty().contains("Media not found or unavailable"))
        }

    @Test
    fun `missing cookies request no network and report not implemented`() =
        runTest {
            val error =
                runCatching { downloader(cookieFile = null).downloadMedia("https://www.threads.com/t/DbiawtjDKPP") }
                    .exceptionOrNull()

            assertTrue(error is DownloadError.NotImplemented)
            assertTrue(requests.isEmpty())
        }

    @Test
    fun `cookies without a session id report not implemented`() =
        runTest {
            val file = writeCookies(".threads.com\tTRUE\t/\tTRUE\t0\tcsrftoken\tx\n")

            val error =
                runCatching { downloader(cookieFile = file).downloadMedia("https://www.threads.com/t/DbiawtjDKPP") }
                    .exceptionOrNull()

            assertTrue(error is DownloadError.NotImplemented)
        }

    @Test
    fun `user id falls back to the session id`() =
        runTest {
            answers[INFO_PATH] = VIDEO_POST_ANSWER
            val file = writeCookies(".threads.com\tTRUE\t/\tTRUE\t0\tsessionid\t777%3Axyz\n")

            downloader(cookieFile = file).downloadMedia("https://www.threads.com/t/DbiawtjDKPP")

            assertBearer(requests.first().headers["Authorization"].orEmpty(), "777", "777:xyz")
        }

    @Test
    fun `surfaces the api failure message`() =
        runTest {
            answers[INFO_PATH] = """{"message":"login_required","status":"fail"}"""

            val error =
                runCatching { downloader().downloadMedia("https://www.threads.com/t/DbiawtjDKPP") }
                    .exceptionOrNull()

            assertTrue(error is DownloadError.DownloadFailed)
            assertTrue(error?.message.orEmpty().contains("login_required"))
        }

    @Test
    fun `share link uses the resolve query`() =
        runTest {
            answers[ThreadsAndroidApi.RESOLVE_SHARE_DOC_ID] =
                """{"data":{"__typename":"Query","xth_resolve_share_url":{"error_message":null,
                  |"original_content_url":"https://www.threads.com/@bob/post/DbiawtjDKPP?xmt=abc&slof=1"}},
                  |"extensions":{"is_final":true}}
                """.trimMargin()
            answers[FEED_PATH] = THREAD_ANSWER

            val result = downloader().downloadMedia("https://www.threads.com/share/ShArE123")

            assertEquals(1, result.items.size)
            assertEquals(2, apiRequests().size)
            val resolve = apiRequests().first()
            assertEquals("POST", resolve.method)
            assertEquals(ThreadsAndroidApi.GRAPHQL_PATH, resolve.url.encodedPath)
            assertTrue(formValues(resolve)["variables"].orEmpty().contains("\"short_code\":\"ShArE123\""))
            assertBearer(resolve.headers["Authorization"].orEmpty(), "123", "123:abc:1")
        }

    @Test
    fun `share link resolve error is surfaced`() =
        runTest {
            answers[ThreadsAndroidApi.RESOLVE_SHARE_DOC_ID] =
                """{"errors":[{"message":"Unauthorized logged out query.","severity":"CRITICAL",
                  |"code":1675002}]}
                """.trimMargin()

            val error =
                runCatching { downloader().downloadMedia("https://www.threads.com/share/ShArE123") }
                    .exceptionOrNull()

            assertTrue(error?.message.orEmpty().contains("Unauthorized logged out query"))
        }

    @Test
    fun `supports threads only`() {
        val downloader = downloader()

        assertTrue(downloader.supports(Platform.THREADS))
        assertFalse(downloader.supports(Platform.INSTAGRAM))
    }

    private fun downloader(cookieFile: File? = defaultCookies()): ThreadsAndroidDownloader =
        ThreadsAndroidDownloader(
            cookieMaterializer = FakeCookieMaterializer(cookieFile),
            engine = OkHttpHttpEngine(),
            workDir = workDir,
            canonicalizer =
                ThreadsUrlCanonicalizer(
                    ThreadsHttpTransport { _, _ -> throw IOException("network disabled in tests") },
                ),
            baseUrl = server.url("/").toString().trimEnd('/'),
        )

    private fun defaultCookies(): File =
        writeCookies(
            "# Netscape HTTP Cookie File\n" +
                "#HttpOnly_.threads.com\tTRUE\t/\tTRUE\t0\tsessionid\t123%3Aabc%3A1\n" +
                ".threads.com\tTRUE\t/\tTRUE\t0\tds_user_id\t123\n" +
                ".threads.com\tTRUE\t/\tTRUE\t0\tcsrftoken\tcsrf-token\n" +
                ".threads.com\tTRUE\t/\tTRUE\t0\tmid\tmid-value\n" +
                ".example.com\tTRUE\t/\tTRUE\t0\tsessionid\tforeign\n",
        )

    private fun writeCookies(content: String): File {
        val file = File(cookieDir, "threads-cookies-${System.nanoTime()}.txt")
        file.writeText(content)
        return file
    }

    private fun apiRequests(): List<RecordedRequest> = requests.filter { it.url.encodedPath.startsWith("/api/") }

    private fun formValues(request: RecordedRequest): Map<String, String> =
        request.body?.utf8().orEmpty()
            .split('&')
            .filter { it.isNotEmpty() }
            .associate { pair ->
                val name = pair.substringBefore('=')
                val value = pair.substringAfter('=', "")
                URLDecoder.decode(name, "UTF-8") to URLDecoder.decode(value, "UTF-8")
            }

    private fun assertBearer(
        header: String,
        wantUserId: String,
        wantSession: String,
    ) {
        val prefix = "Bearer IGT:2:"
        assertTrue("Authorization was $header", header.startsWith(prefix))
        val token = Base64.getDecoder().decode(header.removePrefix(prefix))
        val payload = token.toString(Charsets.UTF_8)
        assertTrue(payload.contains("\"ds_user_id\":\"$wantUserId\""))
        assertTrue(payload.contains("\"sessionid\":\"$wantSession\""))
    }

    private class FakeCookieMaterializer(
        private val file: File?,
    ) : CookieMaterializer {
        override suspend fun materialize(platform: Platform): File? = file

        override suspend fun clear() = Unit
    }

    private companion object {
        const val MEDIA_ID = "3954841119435301839"
        const val FEED_PATH = "/api/v1/text_feed/$MEDIA_ID/replies/"
        const val INFO_PATH = "/api/v1/media/$MEDIA_ID/info/"

        val THREAD_ANSWER =
            """{"containing_thread":{"thread_items":[
              |{"post":{"pk":"42","code":"parent","media_type":2,
              |"video_versions":[{"width":1080,"height":1920,"url":"{{CDN}}/parent.mp4"}]}},
              |{"post":{"pk":"$MEDIA_ID","code":"DbiawtjDKPP","media_type":2,
              |"caption":{"text":"hello world"},"user":{"username":"bob"},
              |"video_versions":[{"width":480,"height":854,"url":"{{CDN}}/low.mp4"},
              |{"width":720,"height":1280,"url":"{{CDN}}/high.mp4"}]}}]},
              |"reply_threads":[{"thread_items":[{"post":{"pk":"7","media_type":2,
              |"video_versions":[{"url":"{{CDN}}/reply.mp4"}]}}]}],"status":"ok"}
            """.trimMargin()

        val VIDEO_POST_ANSWER =
            """{"items":[{"pk":"$MEDIA_ID","id":"${MEDIA_ID}_123","code":"DbiawtjDKPP",
              |"media_type":2,"caption":{"text":"hello world"},"user":{"username":"bob"},
              |"text_post_app_info":{"linked_inline_media":{"pk":"1","code":"other","media_type":2,
              |"video_versions":[{"width":1080,"height":1920,"type":101,"url":"{{CDN}}/linked.mp4"}]}},
              |"video_versions":[{"width":480,"height":854,"type":102,"url":"{{CDN}}/low.mp4"},
              |{"width":720,"height":1280,"type":101,"url":"{{CDN}}/high.mp4"},
              |{"width":640,"height":1136,"type":103,"url":"{{CDN}}/mid.mp4"}]}],
              |"num_results":1,"status":"ok"}
            """.trimMargin()
    }
}
