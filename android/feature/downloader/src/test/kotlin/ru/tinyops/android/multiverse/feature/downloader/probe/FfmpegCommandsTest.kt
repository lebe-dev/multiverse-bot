package ru.tinyops.android.multiverse.feature.downloader.probe

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.tinyops.android.multiverse.core.domain.DownloadError
import java.io.File

class FfmpegCommandsTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val runtime: FfmpegRuntime
        get() =
            FfmpegRuntime(
                binaryPath = "/data/app/lib/libffmpeg.so",
                libraryPath = "/data/ffmpeg/usr/lib:/usr/lib",
                tempDir = temporaryFolder.root.absolutePath,
            )

    @Test
    fun `muxes separate streams without re-encoding`() {
        val command = FfmpegCommands.mux("/work/video.mp4", "/work/audio.m4a", "/work/output.mp4")

        assertTrue(command.containsAll(listOf("-i", "/work/video.mp4", "/work/audio.m4a")))
        assertTrue(command.containsAll(listOf("-map", "0:v:0", "-map", "1:a:0")))
        assertTrue(command.containsAll(listOf("-c", "copy")))
        assertTrue(command.containsAll(listOf("-movflags", "+faststart")))
        assertEquals("/work/output.mp4", command.last())
    }

    @Test
    fun `skips faststart for non mp4 containers`() {
        val command = FfmpegCommands.mux("/work/video.mp4", "/work/audio.m4a", "/work/output.mkv")

        assertFalse(command.contains("-movflags"))
    }

    @Test
    fun `extracts audio in the format implied by the extension`() {
        assertTrue(FfmpegCommands.extractAudio("/work/in.mp4", "/work/out.m4a").containsAll(listOf("-c:a", "aac")))
        assertTrue(
            FfmpegCommands.extractAudio("/work/in.mp4", "/work/out.mp3").containsAll(listOf("-c:a", "libmp3lame")),
        )
        assertTrue(
            FfmpegCommands.extractAudio("/work/in.mp4", "/work/out.wav").containsAll(listOf("-c:a", "pcm_s16le")),
        )
        assertTrue(FfmpegCommands.extractAudio("/work/in.mp4", "/work/out.bin").containsAll(listOf("-c:a", "copy")))
        assertTrue(FfmpegCommands.extractAudio("/work/in.mp4", "/work/out.m4a").contains("-vn"))
    }

    @Test
    fun `removes the audio track without re-encoding the video`() {
        val command = FfmpegCommands.removeAudio("/work/in.mp4", "/work/out.mp4")

        assertTrue(command.containsAll(listOf("-i", "/work/in.mp4", "-map", "0:v:0", "-an", "-c:v", "copy")))
        assertTrue(command.containsAll(listOf("-movflags", "+faststart")))
        assertEquals("/work/out.mp4", command.last())
    }

    @Test
    fun `passes the user agent and remaining headers to the hls download`() {
        val command =
            FfmpegCommands.downloadHls(
                url = "https://example.com/playlist.m3u8",
                outputPath = "/work/out.mp4",
                headers = mapOf("User-Agent" to "browser", "Referer" to "https://example.com"),
            )

        assertTrue(command.containsAll(listOf("-user_agent", "browser")))
        val headersIndex = command.indexOf("-headers")
        assertTrue(headersIndex > 0)
        assertEquals("Referer: https://example.com\r\n", command[headersIndex + 1])
        assertTrue(command.containsAll(listOf("-i", "https://example.com/playlist.m3u8")))
        assertTrue(command.containsAll(listOf("-c", "copy")))
    }

    @Test
    fun `returns the muxed file path`() =
        runBlocking {
            val processor = FfmpegMediaProcessor(runtimeProvider = { runtime }, executor = WritingExecutor())
            val output = File(temporaryFolder.root, "muxed.mp4").absolutePath

            val result = processor.mux("/work/v.mp4", "/work/a.m4a", output)

            assertEquals(output, result)
            assertTrue(File(output).isFile)
        }

    @Test
    fun `fails when ffmpeg exits with an error`() {
        val processor =
            FfmpegMediaProcessor(
                runtimeProvider = { runtime },
                executor = { _, _, _ -> FfmpegResult(exitCode = 1, output = "Invalid data found") },
            )

        val error =
            assertThrows(DownloadError.DownloadFailed::class.java) {
                runBlocking { processor.downloadHls("https://example.com/a.m3u8", "/work/out.mp4") }
            }

        assertTrue(error.message.orEmpty().contains("Invalid data found"))
    }

    @Test
    fun `fails when ffmpeg produces no output`() {
        val processor =
            FfmpegMediaProcessor(
                runtimeProvider = { runtime },
                executor = { _, _, _ -> FfmpegResult(exitCode = 0, output = "") },
            )

        assertThrows(DownloadError.DownloadFailed::class.java) {
            runBlocking { processor.mux("/work/v.mp4", "/work/a.m4a", "/work/missing.mp4") }
        }
    }

    private class WritingExecutor : FfmpegProcessExecutor {
        override suspend fun execute(
            runtime: FfmpegRuntime,
            arguments: List<String>,
            logFile: File,
        ): FfmpegResult {
            File(arguments.last()).writeText("muxed")
            return FfmpegResult(exitCode = 0, output = "")
        }
    }
}
