package ru.tinyops.android.multiverse.feature.downloader.ytdlp

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.PlatformDetector
import ru.tinyops.android.multiverse.core.domain.Quality
import java.io.File

class YtDlpDownloaderTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val platformDetector =
        object : PlatformDetector {
            override fun detect(url: String): Platform =
                when {
                    url.contains("youtube.com") || url.contains("youtu.be") -> Platform.YOUTUBE
                    url.contains("instagram.com") -> Platform.INSTAGRAM
                    url.contains("twitter.com") || url.contains("x.com") -> Platform.TWITTER
                    url.contains("reddit.com") -> Platform.REDDIT
                    url.contains("threads.") -> Platform.THREADS
                    url.contains("giphy.com") -> Platform.GIPHY
                    else -> Platform.UNKNOWN
                }
        }

    @Test
    fun `supports the yt-dlp platforms only`() {
        val downloader = downloader(FakeRunner { YtDlpResult("", "", 0) })

        assertTrue(downloader.supports(Platform.YOUTUBE))
        assertTrue(downloader.supports(Platform.INSTAGRAM))
        assertTrue(downloader.supports(Platform.TWITTER))
        assertTrue(downloader.supports(Platform.REDDIT))
        assertFalse(downloader.supports(Platform.THREADS))
        assertFalse(downloader.supports(Platform.GIPHY))
        assertFalse(downloader.supports(Platform.UNKNOWN))
    }

    @Test
    fun `downloads a video with the default quality selector`() =
        runBlocking {
            val runner = FakeRunner { request -> writeOutput(request, "abc.mp4", "Test title", "Post body") }
            val downloader = downloader(runner)

            val result = downloader.download("https://www.youtube.com/watch?v=abc")

            assertEquals(1, result.items.size)
            val item = result.items.single()
            assertEquals(MediaType.VIDEO, item.type)
            assertTrue(item.filePath.endsWith("abc.mp4"))
            assertEquals(2048L, item.size)
            assertEquals("video/mp4", item.mimeType)
            assertEquals("Test title", result.title)
            assertEquals("Post body", result.description)
            assertEquals(Platform.YOUTUBE, result.platform)

            val request = runner.requests.single()
            assertEquals("https://www.youtube.com/watch?v=abc", request.url)
            assertEquals(qualityFormat(Quality.P720), request.option("--format"))
            assertNotNull(request.option("--output"))
            assertEquals("metadata.txt", File(request.rawArguments[2]).name)
        }

    @Test
    fun `downloads at an explicit quality`() =
        runBlocking {
            val runner = FakeRunner { request -> writeOutput(request, "abc.mp4") }

            downloader(runner).downloadQuality("https://youtu.be/abc", Quality.P1080)

            assertEquals(qualityFormat(Quality.P1080), runner.requests.single().option("--format"))
        }

    @Test
    fun `downloads the best available quality`() =
        runBlocking {
            val runner = FakeRunner { request -> writeOutput(request, "abc.mp4") }

            downloader(runner).downloadBest("https://youtu.be/abc")

            assertEquals(FORMAT_BEST, runner.requests.single().option("--format"))
        }

    @Test
    fun `downloads subtitles next to the video`() =
        runBlocking {
            val runner =
                FakeRunner { request ->
                    writeOutput(request, "abc.mp4")
                    writeFile(request, "abc.ru.vtt")
                    writeFile(request, "abc.en-orig.vtt")
                    YtDlpResult("", "", 0)
                }

            val result = downloader(runner).download("https://youtu.be/abc")

            val item = result.items.single()
            assertEquals(
                listOf("abc.ru.vtt", "abc.en-orig.vtt"),
                item.subtitlePaths.map { File(it).name },
            )
            val request = runner.requests.single()
            assertTrue(request.options.any { it.name == "--write-subs" })
            assertTrue(request.options.any { it.name == "--write-auto-subs" })
            assertEquals("ru.*,en.*", request.option("--sub-langs"))
            assertEquals("vtt", request.option("--convert-subs"))
        }

    @Test
    fun `does not request subtitles for audio`() =
        runBlocking {
            val runner = FakeRunner { request -> writeOutput(request, "abc.m4a") }

            downloader(runner).downloadAudio("https://youtu.be/abc")

            val request = runner.requests.single()
            assertFalse(request.options.any { it.name == "--write-subs" })
            assertFalse(request.options.any { it.name == "--write-auto-subs" })
        }

    @Test
    fun `downloads audio as an m4a track`() =
        runBlocking {
            val runner = FakeRunner { request -> writeOutput(request, "abc.m4a") }

            val result = downloader(runner).downloadAudio("https://youtu.be/abc")

            assertEquals(FORMAT_AUDIO, runner.requests.single().option("--format"))
            assertEquals(MediaType.AUDIO, result.items.single().type)
            assertEquals("audio/mp4", result.items.single().mimeType)
        }

    @Test
    fun `passes the materialized cookie file`() =
        runBlocking {
            val cookieFile = File(temporaryFolder.root, "cookies.txt").apply { writeText("# cookies") }
            val materializer = FakeCookieMaterializer(cookieFile)
            val runner = FakeRunner { request -> writeOutput(request, "abc.mp4") }

            downloader(runner, materializer).download("https://www.instagram.com/p/abc")

            assertEquals(Platform.INSTAGRAM, materializer.requested)
            assertEquals(cookieFile.absolutePath, runner.requests.single().option("--cookies"))
        }

    @Test
    fun `skips cookies when none are stored`() =
        runBlocking {
            val materializer = FakeCookieMaterializer(null)
            val runner = FakeRunner { request -> writeOutput(request, "abc.mp4") }

            downloader(runner, materializer).download("https://youtu.be/abc")

            assertNull(runner.requests.single().option("--cookies"))
        }

    @Test
    fun `rejects unsupported platforms`() {
        val runner = FakeRunner { YtDlpResult("", "", 0) }
        val downloader = downloader(runner)

        assertThrows(DownloadError.UnsupportedPlatform::class.java) {
            runBlocking { downloader.download("https://www.giphy.com/gifs/abc") }
        }
        assertTrue(runner.requests.isEmpty())
    }

    @Test
    fun `reads the format summary from dump json`() =
        runBlocking {
            val runner =
                FakeRunner {
                    YtDlpResult(
                        stdout =
                            """
                            {
                              "title": "Clip",
                              "duration": 30,
                              "formats": [
                                {"height": 720, "vcodec": "avc1", "acodec": "mp4a", "filesize": 4000}
                              ]
                            }
                            """.trimIndent(),
                        stderr = "",
                        exitCode = 0,
                    )
                }

            val summary = downloader(runner).analyzeFormats("https://youtu.be/abc")

            assertEquals("Clip", summary.title)
            assertEquals(720, summary.maxHeight)
            assertEquals(720, summary.entries.single().height)
            val request = runner.requests.single()
            assertTrue(request.options.any { it.name == "--dump-json" })
            assertNull(request.option("--format"))
        }

    @Test
    fun `classifies format analysis errors`() {
        val runner = FakeRunner { YtDlpResult("", "ERROR: [youtube] abc: Private video", 1) }

        assertThrows(DownloadError.ContentUnavailable::class.java) {
            runBlocking { downloader(runner).analyzeFormats("https://youtu.be/abc") }
        }
    }

    @Test
    fun `classifies download errors`() {
        val privateRunner = FakeRunner { YtDlpResult("", "ERROR: [youtube] abc: Private video", 1) }
        assertThrows(DownloadError.ContentUnavailable::class.java) {
            runBlocking { downloader(privateRunner).download("https://youtu.be/abc") }
        }

        val emptyPostRunner =
            FakeRunner { YtDlpResult("", "ERROR: [instagram] abc: There is no video in this post", 1) }
        assertThrows(DownloadError.NoMedia::class.java) {
            runBlocking { downloader(emptyPostRunner).download("https://www.instagram.com/p/abc") }
        }

        val formatRunner = FakeRunner { YtDlpResult("", "ERROR: Requested format is not available", 1) }
        assertThrows(DownloadError.DownloadFailed::class.java) {
            runBlocking { downloader(formatRunner).download("https://youtu.be/abc") }
        }
    }

    @Test
    fun `fails when yt-dlp produces no file`() {
        val runner = FakeRunner { YtDlpResult("", "", 0) }

        assertThrows(DownloadError.DownloadFailed::class.java) {
            runBlocking { downloader(runner).download("https://youtu.be/abc") }
        }
    }

    @Test
    fun `removes the work directory after a failure`() {
        val runner = FakeRunner { request -> YtDlpResult("", "ERROR: boom", 1) }
        val downloader = downloader(runner)

        assertThrows(DownloadError.DownloadFailed::class.java) {
            runBlocking { downloader.downloadMedia("https://youtu.be/abc", YtDlpFormat.Best, processId = "job-1") }
        }

        assertFalse(File(temporaryFolder.root, "ytdlp-job-1").exists())
    }

    @Test
    fun `keeps the downloaded media when only subtitles fail`() =
        runBlocking {
            val runner =
                FakeRunner { request ->
                    writeOutput(request, "abc.mp4")
                    YtDlpResult(
                        stdout = "",
                        stderr =
                            "ERROR: Unable to download video subtitles for 'en': " +
                                "HTTP Error 429: Too Many Requests",
                        exitCode = 1,
                    )
                }

            val result = downloader(runner).download("https://youtu.be/abc")

            assertEquals("abc.mp4", File(result.items.single().filePath).name)
            assertTrue(result.items.single().subtitlePaths.isEmpty())
        }

    @Test
    fun `reports rate limiting when nothing was downloaded`() {
        val runner =
            FakeRunner {
                YtDlpResult(
                    stdout = "",
                    stderr = "ERROR: [youtube] abc: HTTP Error 429: Too Many Requests",
                    exitCode = 1,
                )
            }

        assertThrows(DownloadError.RateLimited::class.java) {
            runBlocking { downloader(runner).download("https://youtu.be/abc") }
        }
    }

    @Test
    fun `forwards progress updates`() =
        runBlocking {
            val runner = FakeRunner { request -> writeOutput(request, "abc.mp4") }
            val updates = mutableListOf<Triple<Float, Long, String>>()

            downloader(runner).downloadMedia(
                url = "https://youtu.be/abc",
                format = YtDlpFormat.Best,
                processId = "job-2",
                onProgress = { progress, eta, line -> updates += Triple(progress, eta, line) },
            )

            assertEquals(Triple(0.5f, 7L, "[download] 50%"), updates.single())
        }

    @Test
    fun `cancels by process id`() {
        val runner = FakeRunner { YtDlpResult("", "", 0) }

        assertTrue(downloader(runner).cancel("job-3"))
        assertEquals(listOf("job-3"), runner.cancelledIds)
    }

    private fun downloader(
        runner: YtDlpProcessRunner,
        cookieMaterializer: CookieMaterializer? = null,
    ): YtDlpDownloader =
        YtDlpDownloader(
            runner = runner,
            platformDetector = platformDetector,
            scratchDirectory = { temporaryFolder.root },
            cookieMaterializer = cookieMaterializer,
        )

    private fun YtDlpRequest.option(name: String): String? = options.firstOrNull { it.name == name }?.value

    private fun writeFile(
        request: YtDlpRequest,
        fileName: String,
    ) {
        val template = request.option("--output") ?: error("missing output template")
        val file = File(template.replace("%(id)s.%(ext)s", fileName))
        file.parentFile?.mkdirs()
        file.writeText("[00:00:00.000 --> 00:00:02.000] hello")
    }

    private fun writeOutput(
        request: YtDlpRequest,
        fileName: String,
        title: String? = null,
        description: String? = null,
    ): YtDlpResult {
        val template = request.option("--output") ?: error("missing output template")
        val file = File(template.replace("%(id)s.%(ext)s", fileName))
        file.parentFile?.mkdirs()
        file.writeBytes(ByteArray(2048))
        if (title != null) {
            File(request.rawArguments[2]).writeText("$title\n")
        }
        if (description != null) {
            File(request.rawArguments[5]).writeText(description)
        }
        return YtDlpResult("", "", 0)
    }

    private class FakeRunner(private val handler: (YtDlpRequest) -> YtDlpResult) : YtDlpProcessRunner {
        val requests = mutableListOf<YtDlpRequest>()
        val cancelledIds = mutableListOf<String>()

        override suspend fun execute(
            request: YtDlpRequest,
            onProgress: YtDlpProgressListener?,
        ): YtDlpResult {
            requests += request
            onProgress?.onProgress(0.5f, 7L, "[download] 50%")
            return handler(request)
        }

        override fun cancel(processId: String): Boolean {
            cancelledIds += processId
            return true
        }
    }

    private class FakeCookieMaterializer(private val file: File?) : CookieMaterializer {
        var requested: Platform? = null

        override suspend fun materialize(platform: Platform): File? {
            requested = platform
            return file
        }

        override suspend fun clear() = Unit
    }
}
