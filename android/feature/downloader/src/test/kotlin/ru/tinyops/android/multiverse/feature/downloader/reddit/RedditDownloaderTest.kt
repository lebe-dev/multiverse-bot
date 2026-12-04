package ru.tinyops.android.multiverse.feature.downloader.reddit

import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.MediaProcessor
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import java.io.File
import java.net.URLEncoder

class RedditDownloaderTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val servers = mutableListOf<MockWebServer>()

    @After
    fun tearDown() {
        servers.forEach { it.close() }
    }

    @Test
    fun `loadRedditCookies keeps valid reddit cookies and appends over18`() {
        val file = temporaryFolder.newFile("cookies.txt")
        file.writeText(
            listOf(
                "# Netscape HTTP Cookie File",
                ".reddit.com\tTRUE\t/\tTRUE\t1800000000\treddit_session\tvalid_sess",
                "#HttpOnly_.www.reddit.com\tTRUE\t/\tTRUE\t0\ttoken_v2\tjwt_token",
                ".reddit.com\tTRUE\t/\tTRUE\t1600000000\texpired_cookie\told",
                ".youtube.com\tTRUE\t/\tTRUE\t1800000000\tSID\tnot_reddit",
            ).joinToString("\n"),
        )

        val header = loadRedditCookies(file, 1_700_000_000)

        assertTrue(header.contains("reddit_session=valid_sess"))
        assertTrue(header.contains("token_v2=jwt_token"))
        assertTrue(header.contains("over18=1"))
        assertFalse(header.contains("expired_cookie"))
        assertFalse(header.contains("SID="))
    }

    @Test
    fun `landscape dash manifest picks 720p H264 and best audio`() {
        val manifest =
            """<?xml version="1.0" encoding="UTF-8"?>
            <MPD>
              <Period>
                <AdaptationSet contentType="video" mimeType="video/mp4">
                  <Representation id="1" codecs="avc1.4d401e" width="640" height="360" bandwidth="500000">
                    <BaseURL>CMAF_360.mp4</BaseURL>
                  </Representation>
                  <Representation id="2" codecs="avc1.4d401f" width="1280" height="720" bandwidth="2000000">
                    <BaseURL>CMAF_720.mp4</BaseURL>
                  </Representation>
                  <Representation id="3" codecs="avc1.640028" width="1920" height="1080" bandwidth="4500000">
                    <BaseURL>CMAF_1080.mp4</BaseURL>
                  </Representation>
                </AdaptationSet>
                <AdaptationSet contentType="audio" mimeType="audio/mp4">
                  <Representation id="4" codecs="mp4a.40.2" bandwidth="64000">
                    <BaseURL>CMAF_AUDIO_64.mp4</BaseURL>
                  </Representation>
                  <Representation id="5" codecs="mp4a.40.2" bandwidth="128000">
                    <BaseURL>CMAF_AUDIO_128.mp4</BaseURL>
                  </Representation>
                </AdaptationSet>
              </Period>
            </MPD>"""

        val streams = RedditDash.parse(manifest.toByteArray(), "https://v.redd.it/abc123/DASHPlaylist.mpd", 720)

        assertEquals("https://v.redd.it/abc123/CMAF_720.mp4", streams.videoUrl)
        assertEquals("https://v.redd.it/abc123/CMAF_AUDIO_128.mp4", streams.audioUrl)
    }

    @Test
    fun `vertical dash manifest matches the 720 cap`() {
        val manifest =
            """<?xml version="1.0" encoding="UTF-8"?>
            <MPD>
              <Period>
                <AdaptationSet contentType="video" mimeType="video/mp4">
                  <Representation id="1" codecs="avc1.4d401f" width="720" height="1280" bandwidth="2000000">
                    <BaseURL>DASH_720.mp4</BaseURL>
                  </Representation>
                  <Representation id="2" codecs="avc1.640028" width="1080" height="1920" bandwidth="4500000">
                    <BaseURL>DASH_1080.mp4</BaseURL>
                  </Representation>
                </AdaptationSet>
              </Period>
            </MPD>"""

        val streams = RedditDash.parse(manifest.toByteArray(), "https://v.redd.it/vert/DASHPlaylist.mpd", 720)

        assertEquals("https://v.redd.it/vert/DASH_720.mp4", streams.videoUrl)
        assertNull(streams.audioUrl)
    }

    @Test
    fun `all tracks above the cap picks the smallest`() {
        val manifest =
            """<?xml version="1.0" encoding="UTF-8"?>
            <MPD>
              <Period>
                <AdaptationSet contentType="video" mimeType="video/mp4">
                  <Representation id="1" codecs="avc1.640028" width="1920" height="1080" bandwidth="4000000">
                    <BaseURL>DASH_1080.mp4</BaseURL>
                  </Representation>
                  <Representation id="2" codecs="avc1.640033" width="3840" height="2160" bandwidth="8000000">
                    <BaseURL>DASH_2160.mp4</BaseURL>
                  </Representation>
                </AdaptationSet>
              </Period>
            </MPD>"""

        val streams = RedditDash.parse(manifest.toByteArray(), "https://v.redd.it/4k/DASHPlaylist.mpd", 720)

        assertEquals("https://v.redd.it/4k/DASH_1080.mp4", streams.videoUrl)
    }

    @Test
    fun `native video post is parsed with decoded title and url`() {
        val body =
            """[{"data":{"children":[{"data":{
                "title":"Cool &amp; Fast",
                "secure_media":{"reddit_video":{
                    "dash_url":"https://v.redd.it/xyz/DASHPlaylist.mpd?a=1&amp;b=2",
                    "fallback_url":"https://v.redd.it/xyz/DASH_720.mp4",
                    "is_gif":false
                }}
            }}]}}]"""

        val media = RedditPostParser.parse(body)

        assertTrue(media is ExtractedMedia.Video)
        val video = (media as ExtractedMedia.Video).video
        assertEquals("Cool & Fast", media.title)
        assertEquals("https://v.redd.it/xyz/DASHPlaylist.mpd?a=1&b=2", video.dashUrl)
        assertFalse(video.isGif)
    }

    @Test
    fun `crosspost inherits the parent video`() {
        val body =
            """[{"data":{"children":[{"data":{
                "title":"Crosspost Title",
                "crosspost_parent_list":[{
                    "title":"Parent Title",
                    "secure_media":{"reddit_video":{
                        "dash_url":"https://v.redd.it/parent/DASHPlaylist.mpd",
                        "is_gif":true
                    }}
                }]
            }}]}}]"""

        val media = RedditPostParser.parse(body)

        assertTrue(media is ExtractedMedia.Video)
        val video = (media as ExtractedMedia.Video)
        assertEquals("Crosspost Title", video.title)
        assertTrue(video.video.isGif)
        assertEquals("https://v.redd.it/parent/DASHPlaylist.mpd", video.video.dashUrl)
    }

    @Test
    fun `gallery preserves item order and kinds`() {
        val body =
            """[{"data":{"children":[{"data":{
                "title":"Album",
                "is_gallery":true,
                "gallery_data":{"items":[{"media_id":"second"},{"media_id":"first"}]},
                "media_metadata":{
                    "first":{"status":"valid","e":"Image","m":"image/png","s":{"u":"https://i.redd.it/1.png"}},
                    "second":{"status":"valid","e":"AnimatedImage","m":"image/gif","s":{"mp4":"https://preview.redd.it/2.mp4"}}
                }
            }}]}}]"""

        val media = RedditPostParser.parse(body)

        assertTrue(media is ExtractedMedia.Items)
        val items = (media as ExtractedMedia.Items).items
        assertEquals(2, items.size)
        assertEquals(MediaType.ANIMATION, items[0].type)
        assertEquals(".mp4", items[0].ext)
        assertEquals(MediaType.PHOTO, items[1].type)
        assertEquals(".png", items[1].ext)
    }

    @Test
    fun `gif prefers the mp4 preview variant`() {
        val body =
            """[{"data":{"children":[{"data":{
                "title":"Funny GIF",
                "url_overridden_by_dest":"https://i.redd.it/anim.gif",
                "post_hint":"image",
                "preview":{"images":[{"variants":{"mp4":{"source":{"url":"https://preview.redd.it/anim.mp4?format=mp4"}}}}]}
            }}]}}]"""

        val media = RedditPostParser.parse(body)

        assertTrue(media is ExtractedMedia.Items)
        val items = (media as ExtractedMedia.Items).items
        assertEquals(1, items.size)
        assertEquals(MediaType.ANIMATION, items[0].type)
        assertEquals(".mp4", items[0].ext)
    }

    @Test
    fun `removed post maps to content unavailable`() {
        val body =
            """[{"data":{"children":[{"data":{
                "title":"Deleted",
                "removed_by_category":"moderator"
            }}]}}]"""

        assertThrows(DownloadError.ContentUnavailable::class.java) { RedditPostParser.parse(body) }
    }

    @Test
    fun `text post maps to no media`() {
        val body =
            """[{"data":{"children":[{"data":{
                "title":"Discussion",
                "is_self":true,
                "domain":"self.golang"
            }}]}}]"""

        assertThrows(DownloadError.NoMedia::class.java) { RedditPostParser.parse(body) }
    }

    @Test
    fun `external video host is not a definitive answer`() {
        val body =
            """[{"data":{"children":[{"data":{
                "title":"External Clip",
                "domain":"streamable.com",
                "post_hint":"rich:video",
                "url":"https://streamable.com/abc123"
            }}]}}]"""

        val error = assertThrows(DownloadError.DownloadFailed::class.java) { RedditPostParser.parse(body) }
        assertFalse(error.isExpected)
    }

    @Test
    fun `preview format mp4 is detected as animation`() {
        val (type, extension) = RedditUrl.mediaType("https://preview.redd.it/abc123.gif?format=mp4&s=deadbeef")

        assertEquals(MediaType.ANIMATION, type)
        assertEquals(".mp4", extension)
    }

    @Test
    fun `video with audio is muxed and the reddit cookie is sent`() =
        runTest {
            var base = ""
            var receivedCookie = ""
            lateinit var server: MockWebServer
            server =
                startServer { request ->
                    when (request.url.encodedPath) {
                        "/comments/1abc2de.json" -> {
                            receivedCookie = request.headers["Cookie"].orEmpty()
                            okResponse(
                                """[{"data":{"children":[{"data":{
                                "title":"Demo Video",
                                "secure_media":{"reddit_video":{
                                    "dash_url":"$base/v/DASHPlaylist.mpd",
                                    "is_gif":false
                                }}
                            }}]}}]""",
                            )
                        }
                        "/v/DASHPlaylist.mpd" ->
                            okResponse(
                                """<?xml version="1.0"?>
                            <MPD><Period>
                              <AdaptationSet contentType="video" mimeType="video/mp4">
                                <Representation codecs="avc1.4d401f" width="1280" height="720" bandwidth="1500000">
                                  <BaseURL>CMAF_720.mp4</BaseURL>
                                </Representation>
                              </AdaptationSet>
                              <AdaptationSet contentType="audio" mimeType="audio/mp4">
                                <Representation codecs="mp4a.40.2" bandwidth="128000">
                                  <BaseURL>CMAF_AUDIO_128.mp4</BaseURL>
                                </Representation>
                              </AdaptationSet>
                            </Period></MPD>""",
                            )
                        "/v/CMAF_720.mp4" -> okResponse("VIDEO-BYTES")
                        "/v/CMAF_AUDIO_128.mp4" -> okResponse("AUDIO-BYTES")
                        else -> notFoundResponse()
                    }
                }
            base = server.url("/").toString().trimEnd('/')

            val cookies = temporaryFolder.newFile("cookies.txt")
            cookies.writeText(".reddit.com\tTRUE\t/\tTRUE\t0\treddit_session\tchat1_token\n")
            val processor = FakeMediaProcessor()
            val downloader =
                downloader(
                    server = server,
                    materializer = FakeCookieMaterializer(cookies),
                    processor = processor,
                )

            val result = downloader.download("https://www.reddit.com/r/test/comments/1abc2de/demo/")

            assertTrue(receivedCookie.contains("reddit_session=chat1_token"))
            assertTrue(receivedCookie.contains("over18=1"))
            assertEquals("Demo Video", result.title)
            assertEquals(1, result.items.size)
            assertEquals(MediaType.VIDEO, result.items[0].type)
            assertEquals("VIDEO-BYTES", processor.muxedVideo)
            assertEquals("AUDIO-BYTES", processor.muxedAudio)
        }

    @Test
    fun `private subreddit 403 maps to content unavailable`() =
        runTest {
            val server = startServer { response(403, """{"reason":"private","message":"Forbidden","error":403}""") }

            val downloader = downloader(server)

            val error =
                runCatching {
                    downloader.download(
                        "https://www.reddit.com/r/secret/comments/1abc2de/",
                    )
                }.exceptionOrNull()

            assertTrue(error is DownloadError.ContentUnavailable)
        }

    @Test
    fun `falls back to the second api host when the first is blocked`() =
        runTest {
            val blocked = startServer { response(403, "<html>Whoa there</html>") }
            var okBase = ""
            lateinit var okServer: MockWebServer
            okServer =
                startServer { request ->
                    when (request.url.encodedPath) {
                        "/comments/1abc2de.json" ->
                            okResponse(
                                """[{"data":{"children":[{"data":{
                                "title":"Photo",
                                "post_hint":"image",
                                "url_overridden_by_dest":"$okBase/img.jpg"
                            }}]}}]""",
                            )
                        "/img.jpg" -> okResponse("JPEGDATA")
                        else -> notFoundResponse()
                    }
                }
            okBase = okServer.url("/").toString().trimEnd('/')

            val downloader =
                downloader(
                    server = okServer,
                    apiHosts = listOf(blocked.url("/").toString(), okServer.url("/").toString()),
                )

            val result = downloader.download("https://www.reddit.com/r/pics/comments/1abc2de/")

            assertEquals(1, result.items.size)
            assertEquals(MediaType.PHOTO, result.items[0].type)
            assertEquals("JPEGDATA".length.toLong(), result.items[0].size)
        }

    @Test
    fun `direct v redd it falls back to the cdn manifest when resolution fails`() =
        runTest {
            lateinit var server: MockWebServer
            server =
                startServer { request ->
                    when (request.url.encodedPath) {
                        "/xyz987/DASHPlaylist.mpd" ->
                            okResponse(
                                """<?xml version="1.0"?>
                            <MPD><Period>
                              <AdaptationSet contentType="video" mimeType="video/mp4">
                                <Representation codecs="avc1.4d401f" width="1280" height="720" bandwidth="1500000">
                                  <BaseURL>DASH_720.mp4</BaseURL>
                                </Representation>
                              </AdaptationSet>
                            </Period></MPD>""",
                            )
                        "/xyz987/DASH_720.mp4" -> okResponse("DIRECT-VIDEO")
                        else -> response(403, "blocked")
                    }
                }

            val apiClient =
                OkHttpClient.Builder()
                    .followRedirects(false)
                    .addInterceptor { chain ->
                        val request = chain.request()
                        val rewritten =
                            if (request.url.host == "v.redd.it") {
                                request.newBuilder().url(server.url(request.url.encodedPath)).build()
                            } else {
                                request
                            }
                        chain.proceed(rewritten)
                    }.build()

            val downloader =
                downloader(
                    server = server,
                    apiClient = apiClient,
                    vRedditBase = server.url("/").toString(),
                )

            val result = downloader.download("https://v.redd.it/xyz987")

            assertEquals(1, result.items.size)
            assertEquals("DIRECT-VIDEO".length.toLong(), result.items[0].size)
        }

    @Test
    fun `share link redirecting through over18 extracts the post id`() =
        runTest {
            var base = ""
            lateinit var server: MockWebServer
            server =
                startServer { request ->
                    when (request.url.encodedPath) {
                        "/r/nsfw/s/ShareToken" -> {
                            val destination = "https://www.reddit.com/r/nsfw/comments/1nsfw99/clip/"
                            MockResponse.Builder()
                                .code(302)
                                .setHeader(
                                    "Location",
                                    "https://www.reddit.com/over18?dest=${URLEncoder.encode(destination, "UTF-8")}",
                                ).build()
                        }
                        "/comments/1nsfw99.json" ->
                            okResponse(
                                """[{"data":{"children":[{"data":{
                                "title":"NSFW GIF",
                                "post_hint":"image",
                                "url_overridden_by_dest":"$base/clip.gif"
                            }}]}}]""",
                            )
                        "/clip.gif" -> okResponse("GIF89a")
                        else -> notFoundResponse()
                    }
                }
            base = server.url("/").toString().trimEnd('/')

            val downloader = downloader(server)

            val result = downloader.download("$base/r/nsfw/s/ShareToken")

            assertEquals(1, result.items.size)
            assertEquals(MediaType.ANIMATION, result.items[0].type)
            assertEquals("NSFW GIF", result.title)
        }

    @Test
    fun `uses the embed page when the comments json is blocked`() =
        runTest {
            lateinit var base: String
            lateinit var server: MockWebServer
            server =
                startServer { request ->
                    when {
                        request.url.encodedPath == "/r/test/s/ShareToken" ->
                            MockResponse.Builder()
                                .code(302)
                                .setHeader("Location", "https://www.reddit.com/r/test/comments/1abc2de/")
                                .build()
                        request.url.encodedPath == "/comments/1abc2de.json" ->
                            response(403, "<html>You've been blocked by network security.</html>")
                        request.url.encodedPath == "/r/test/comments/1abc2de/" ->
                            okResponse(embedPage("$base/v/clip.mp4", title = "Embedded Video"))
                        request.url.encodedPath == "/v/clip.mp4" -> okResponse("EMBED-VIDEO")
                        else -> notFoundResponse()
                    }
                }
            base = server.url("/").toString().trimEnd('/')

            val downloader = downloader(server)

            val result = downloader.download("$base/r/test/s/ShareToken")

            assertEquals("Embedded Video", result.title)
            assertEquals(1, result.items.size)
            assertEquals(MediaType.VIDEO, result.items[0].type)
            assertEquals("EMBED-VIDEO".length.toLong(), result.items[0].size)
        }

    @Test
    fun `uses the embed page for a canonical post when the json is blocked`() =
        runTest {
            lateinit var base: String
            lateinit var server: MockWebServer
            server =
                startServer { request ->
                    when {
                        request.url.encodedPath == "/comments/1abc2de.json" ->
                            response(403, "<html>blocked</html>")
                        request.url.encodedPath == "/r/test/comments/1abc2de/" ->
                            okResponse(embedPage("$base/v/clip.mp4", title = "Video"))
                        request.url.encodedPath == "/v/clip.mp4" -> okResponse("BYTES")
                        else -> notFoundResponse()
                    }
                }
            base = server.url("/").toString().trimEnd('/')

            val result = downloader(server).download("https://www.reddit.com/r/test/comments/1abc2de/")

            assertEquals("Video", result.title)
            assertEquals(1, result.items.size)
        }

    @Test
    fun `resolves the subreddit from the crawler page for a bare post id`() =
        runTest {
            lateinit var base: String
            lateinit var server: MockWebServer
            server =
                startServer { request ->
                    when {
                        request.url.encodedPath == "/comments/1abc2de.json" ->
                            response(403, "<html>blocked</html>")
                        request.url.encodedPath == "/comments/1abc2de/" ->
                            okResponse(
                                """<html><head><meta property="og:url" """ +
                                    """content="https://www.reddit.com/r/test/comments/1abc2de/clip/"></head></html>""",
                            )
                        request.url.encodedPath == "/r/test/comments/1abc2de/" ->
                            okResponse(embedPage("$base/v/clip.mp4", title = "Bare Id"))
                        request.url.encodedPath == "/v/clip.mp4" -> okResponse("BYTES")
                        else -> notFoundResponse()
                    }
                }
            base = server.url("/").toString().trimEnd('/')

            val result = downloader(server).download("https://www.reddit.com/comments/1abc2de/")

            assertEquals("Bare Id", result.title)
            assertEquals(1, result.items.size)
        }

    @Test
    fun `blocked json and blocked embed report a failure`() =
        runTest {
            val server = startServer { response(403, "<html>blocked</html>") }

            val error =
                runCatching {
                    downloader(server).download("https://www.reddit.com/r/test/comments/1abc2de/")
                }.exceptionOrNull()

            assertTrue(error is DownloadError.DownloadFailed)
        }

    private fun embedPage(
        packagedUrl: String,
        title: String,
    ): String =
        """
        <html><body>
          <h1>$title</h1>
          <shreddit-player src="https://v.redd.it/abc123/HLSPlaylist.m3u8"
            packaged-media-json="{&quot;playbackMp4s&quot;:{&quot;duration&quot;:34,&quot;permutations&quot;:[
              {&quot;source&quot;:{&quot;bitrateBps&quot;:140788,&quot;dimensions&quot;:{&quot;height&quot;:220,&quot;width&quot;:392},&quot;url&quot;:&quot;https://packaged-media.redd.it/abc123/pb/m2-res_220p.mp4&quot;}},
              {&quot;source&quot;:{&quot;bitrateBps&quot;:1723918,&quot;dimensions&quot;:{&quot;height&quot;:720,&quot;width&quot;:1280},&quot;url&quot;:&quot;$packagedUrl&quot;}}
            ]}}"></shreddit-player>
          <shreddit-screenview-data data="{&quot;post&quot;:{&quot;id&quot;:&quot;t3_1abc2de&quot;,&quot;url&quot;:&quot;https://v.redd.it/abc123&quot;,&quot;type&quot;:&quot;video&quot;}}"></shreddit-screenview-data>
        </body></html>
        """.trimIndent()

    private fun downloader(
        server: MockWebServer,
        materializer: CookieMaterializer = FakeCookieMaterializer(null),
        processor: MediaProcessor = FakeMediaProcessor(),
        apiHosts: List<String> = listOf(server.url("/").toString()),
        vRedditBase: String = server.url("/").toString(),
        embedBase: String = server.url("/").toString(),
        apiClient: OkHttpClient = OkHttpClient.Builder().followRedirects(false).build(),
        cdnClient: OkHttpClient = OkHttpClient(),
    ): RedditDownloader =
        RedditDownloader(
            cookieMaterializer = materializer,
            mediaProcessor = processor,
            userAgent = "test-ua",
            apiClient = apiClient,
            cdnClient = cdnClient,
            apiHosts = apiHosts,
            vRedditBase = vRedditBase,
            embedBase = embedBase,
            tempDirectoryFactory = { File(temporaryFolder.root, "reddit").apply { mkdirs() } },
        )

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

    private fun okResponse(body: String): MockResponse = MockResponse.Builder().code(200).body(body).build()

    private fun notFoundResponse(): MockResponse = MockResponse.Builder().code(404).body("").build()

    private fun response(
        code: Int,
        body: String,
    ): MockResponse = MockResponse.Builder().code(code).body(body).build()

    private class FakeCookieMaterializer(
        private val file: File?,
    ) : CookieMaterializer {
        override suspend fun materialize(platform: Platform): File? = file

        override suspend fun clear() = Unit
    }

    private class FakeMediaProcessor : MediaProcessor {
        var muxedVideo: String = ""
        var muxedAudio: String = ""

        override suspend fun mux(
            videoPath: String,
            audioPath: String,
            outputPath: String,
        ): String {
            muxedVideo = File(videoPath).readText()
            muxedAudio = File(audioPath).readText()
            File(outputPath).writeText(muxedVideo + muxedAudio)
            return outputPath
        }

        override suspend fun extractAudio(
            inputPath: String,
            outputPath: String,
        ): String = error("extractAudio is not used by the reddit tests")

        override suspend fun removeAudio(
            inputPath: String,
            outputPath: String,
        ): String = error("removeAudio is not used by the reddit tests")

        override suspend fun downloadHls(
            url: String,
            outputPath: String,
            headers: Map<String, String>,
        ): String {
            File(outputPath).writeText("HLS-BYTES")
            return outputPath
        }
    }
}
