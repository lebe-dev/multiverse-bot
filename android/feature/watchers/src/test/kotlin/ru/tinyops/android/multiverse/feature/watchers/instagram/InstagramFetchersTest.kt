package ru.tinyops.android.multiverse.feature.watchers.instagram

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpProcessRunner
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpProgressListener
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpRequest
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpResult
import ru.tinyops.android.multiverse.feature.watchers.FakeCookieMaterializer
import ru.tinyops.android.multiverse.feature.watchers.FakeYtDlpRunner
import java.io.File
import java.io.IOException
import java.time.Instant

class InstagramFetchersTest {
    @Rule
    @JvmField
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `story fetcher lists ids through yt-dlp`() =
        runTest {
            val runner =
                FakeYtDlpRunner(
                    YtDlpResult(
                        """{"entries":[{"id":"s1","timestamp":1711234567},{"id":"s2","timestamp":1711234890}]}""",
                        "",
                        0,
                    ),
                )
            val cookie = temporaryFolder.newFile("cookies.txt").apply { writeText("cookies") }
            val fetcher = InstagramStoryFetcher(runner, FakeCookieMaterializer(cookie), temporaryFolder.root)

            val stories = fetcher.fetchStoryIds("natgeo")

            assertEquals(listOf("s1", "s2"), stories.map { it.storyId })
            assertEquals(Instant.ofEpochSecond(1711234567), stories[0].timestamp)
            val request = runner.requests.single()
            assertEquals("https://www.instagram.com/stories/natgeo/", request.url)
            assertTrue(request.rawArguments.contains("--cookies"))
            assertTrue(request.rawArguments.contains(cookie.absolutePath))
        }

    @Test
    fun `story fetcher fails when yt-dlp fails`() =
        runTest {
            val runner = FakeYtDlpRunner(YtDlpResult("", "ERROR", 1))
            val fetcher = InstagramStoryFetcher(runner, FakeCookieMaterializer(), temporaryFolder.root)

            assertThrows(IOException::class.java) {
                kotlinx.coroutines.runBlocking { fetcher.fetchStoryIds("natgeo") }
            }
        }

    @Test
    fun `story download returns the file written by yt-dlp`() =
        runTest {
            val runner = FileWritingRunner()
            val fetcher = InstagramStoryFetcher(runner, FakeCookieMaterializer(), temporaryFolder.root)

            val media = fetcher.downloadStory("natgeo", "s1")

            assertEquals("s1", media.storyId)
            assertEquals("natgeo", media.username)
            assertEquals(MediaType.VIDEO, media.type)
            assertTrue(File(media.filePath).isFile)
        }

    @Test
    fun `story download fails when no file is written`() =
        runTest {
            val runner = FakeYtDlpRunner(YtDlpResult("", "", 0))
            val fetcher = InstagramStoryFetcher(runner, FakeCookieMaterializer(), temporaryFolder.root)

            assertThrows(IOException::class.java) {
                kotlinx.coroutines.runBlocking { fetcher.downloadStory("natgeo", "s1") }
            }
        }

    @Test
    fun `post fetcher asks for the recent posts`() =
        runTest {
            val runner =
                FakeYtDlpRunner(
                    YtDlpResult(
                        """{"entries":[{"id":"p1","url":"https://www.instagram.com/p/p1/",""" +
                            """"title":"Hello","timestamp":1700000000}]}""",
                        "",
                        0,
                    ),
                )
            val fetcher = InstagramPostFetcher(runner, FakeCookieMaterializer())

            val posts = fetcher.fetchPosts("natgeo")

            assertEquals(1, posts.size)
            assertEquals("p1", posts[0].postId)
            assertEquals("Hello", posts[0].title)
            val request = runner.requests.single()
            assertEquals("https://www.instagram.com/natgeo/", request.url)
            assertTrue(request.rawArguments.contains("--playlist-end"))
            assertTrue(request.rawArguments.contains("20"))
        }

    @Test
    fun `media type comes from the file extension`() {
        assertEquals(MediaType.VIDEO, InstagramMediaFiles.detectMediaType("s1.mp4"))
        assertEquals(MediaType.VIDEO, InstagramMediaFiles.detectMediaType("s1.mkv"))
        assertEquals(MediaType.VIDEO, InstagramMediaFiles.detectMediaType("s1.webm"))
        assertEquals(MediaType.VIDEO, InstagramMediaFiles.detectMediaType("s1.mov"))
        assertEquals(MediaType.PHOTO, InstagramMediaFiles.detectMediaType("s1.jpg"))
        assertEquals(MediaType.PHOTO, InstagramMediaFiles.detectMediaType("s1.webp"))
        assertEquals(MediaType.PHOTO, InstagramMediaFiles.detectMediaType("s1.png"))
    }

    @Test
    fun `file lookup prefers the story id and falls back to the first file`() {
        val directory = temporaryFolder.root
        val files = listOf(File(directory, "AAA.mp4"), File(directory, "BBB.mp4"), File(directory, "CCC.mp4"))

        assertEquals("BBB.mp4", InstagramMediaFiles.findFileById(files, "BBB")?.name)
        assertEquals("AAA.mp4", InstagramMediaFiles.findFileById(files, "MISSING")?.name)
    }

    private class FileWritingRunner : YtDlpProcessRunner {
        override suspend fun execute(
            request: YtDlpRequest,
            onProgress: YtDlpProgressListener?,
        ): YtDlpResult {
            val template = request.rawArguments[request.rawArguments.indexOf("-o") + 1]
            val path = template.replace("%(id)s", "s1").replace("%(ext)s", "mp4")
            File(path).writeText("media")
            return YtDlpResult("", "", 0)
        }

        override fun cancel(processId: String): Boolean = false
    }
}
