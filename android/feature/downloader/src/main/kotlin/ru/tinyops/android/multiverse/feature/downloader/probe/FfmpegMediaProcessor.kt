package ru.tinyops.android.multiverse.feature.downloader.probe

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.MediaProcessor
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Location and environment of the bundled ffmpeg binary. */
data class FfmpegRuntime(
    val binaryPath: String,
    val libraryPath: String,
    val tempDir: String,
) {
    /** Environment entries the binary needs to find its shared libraries and temp space. */
    fun environment(): Map<String, String> =
        mapOf(
            "LD_LIBRARY_PATH" to libraryPath,
            "TMPDIR" to tempDir,
        )
}

/** Outcome of an ffmpeg run. */
data class FfmpegResult(
    val exitCode: Int,
    val output: String,
)

/** Runs the bundled ffmpeg binary. Tests can replace it with a fake. */
fun interface FfmpegProcessExecutor {
    suspend fun execute(
        runtime: FfmpegRuntime,
        arguments: List<String>,
        logFile: File,
    ): FfmpegResult
}

/** Runs ffmpeg through [ProcessBuilder] and captures its combined output in [logFile]. */
class ProcessBuilderFfmpegExecutor : FfmpegProcessExecutor {
    override suspend fun execute(
        runtime: FfmpegRuntime,
        arguments: List<String>,
        logFile: File,
    ): FfmpegResult =
        withContext(Dispatchers.IO) {
            logFile.parentFile?.mkdirs()
            logFile.delete()
            val process =
                ProcessBuilder(listOf(runtime.binaryPath) + arguments)
                    .redirectErrorStream(true)
                    .redirectOutput(logFile)
                    .apply { environment().putAll(runtime.environment()) }
                    .start()
            try {
                while (process.isAlive) {
                    if (!currentCoroutineContext().isActive) {
                        terminateProcess(process)
                        throw CancellationException("ffmpeg process cancelled")
                    }
                    process.waitFor(POLL_INTERVAL_MILLIS, TimeUnit.MILLISECONDS)
                }
                FfmpegResult(exitCode = process.exitValue(), output = readLogCapped(logFile))
            } finally {
                terminateProcess(process)
            }
        }

    private fun terminateProcess(process: Process) {
        if (!process.isAlive) return
        process.destroy()
        if (!process.waitFor(TERMINATE_GRACE_MILLIS, TimeUnit.MILLISECONDS)) {
            process.destroyForcibly()
        }
    }

    private fun readLogCapped(logFile: File): String {
        if (!logFile.isFile) return ""
        return logFile.inputStream().use { input ->
            val bytes = ByteArray(MAX_LOG_BYTES)
            var total = 0
            while (total < bytes.size) {
                val read = input.read(bytes, total, bytes.size - total)
                if (read == -1) break
                total += read
            }
            String(bytes, 0, total, Charsets.UTF_8)
        }
    }

    private companion object {
        const val POLL_INTERVAL_MILLIS = 200L
        const val TERMINATE_GRACE_MILLIS = 1_000L
        const val MAX_LOG_BYTES = 256 * 1024
    }
}

/** Builds the ffmpeg argument lists used by [FfmpegMediaProcessor]. */
internal object FfmpegCommands {
    private val BASE = listOf("-y", "-hide_banner", "-loglevel", "error")
    private val FASTSTART_CONTAINERS = setOf("mp4", "m4v", "mov")

    fun mux(
        videoPath: String,
        audioPath: String,
        outputPath: String,
    ): List<String> =
        buildList {
            addAll(BASE)
            add("-i")
            add(videoPath)
            add("-i")
            add(audioPath)
            add("-map")
            add("0:v:0")
            add("-map")
            add("1:a:0")
            add("-c")
            add("copy")
            addFaststart(outputPath)
            add(outputPath)
        }

    fun extractAudio(
        inputPath: String,
        outputPath: String,
    ): List<String> =
        buildList {
            addAll(BASE)
            add("-i")
            add(inputPath)
            add("-vn")
            when (File(outputPath).extension.lowercase()) {
                "mp3" -> addAll(listOf("-c:a", "libmp3lame", "-q:a", "2"))
                "opus", "ogg" -> addAll(listOf("-c:a", "libopus", "-b:a", "128k"))
                "wav" -> addAll(listOf("-c:a", "pcm_s16le"))
                "m4a", "mp4", "aac" -> addAll(listOf("-c:a", "aac", "-b:a", "192k"))
                else -> addAll(listOf("-c:a", "copy"))
            }
            add(outputPath)
        }

    fun removeAudio(
        inputPath: String,
        outputPath: String,
    ): List<String> =
        buildList {
            addAll(BASE)
            add("-i")
            add(inputPath)
            add("-map")
            add("0:v:0")
            add("-an")
            add("-c:v")
            add("copy")
            addFaststart(outputPath)
            add(outputPath)
        }

    fun downloadHls(
        url: String,
        outputPath: String,
        headers: Map<String, String>,
    ): List<String> =
        buildList {
            addAll(BASE)
            headers.entries.firstOrNull { it.key.equals(USER_AGENT, ignoreCase = true) }?.let {
                add("-user_agent")
                add(it.value)
            }
            val extraHeaders = headers.filterKeys { !it.equals(USER_AGENT, ignoreCase = true) }
            if (extraHeaders.isNotEmpty()) {
                add("-headers")
                add(extraHeaders.entries.joinToString(separator = "\r\n") { "${it.key}: ${it.value}" } + "\r\n")
            }
            add("-i")
            add(url)
            add("-c")
            add("copy")
            addFaststart(outputPath)
            add(outputPath)
        }

    private fun MutableList<String>.addFaststart(outputPath: String) {
        if (File(outputPath).extension.lowercase() in FASTSTART_CONTAINERS) {
            add("-movflags")
            add("+faststart")
        }
    }

    private const val USER_AGENT = "User-Agent"
}

/** Muxes, extracts audio, and downloads HLS playlists with the bundled ffmpeg binary. */
class FfmpegMediaProcessor(
    private val runtimeProvider: suspend () -> FfmpegRuntime,
    private val executor: FfmpegProcessExecutor = ProcessBuilderFfmpegExecutor(),
) : MediaProcessor {
    override suspend fun mux(
        videoPath: String,
        audioPath: String,
        outputPath: String,
    ): String = run(FfmpegCommands.mux(videoPath, audioPath, outputPath), outputPath)

    override suspend fun extractAudio(
        inputPath: String,
        outputPath: String,
    ): String = run(FfmpegCommands.extractAudio(inputPath, outputPath), outputPath)

    override suspend fun removeAudio(
        inputPath: String,
        outputPath: String,
    ): String = run(FfmpegCommands.removeAudio(inputPath, outputPath), outputPath)

    override suspend fun downloadHls(
        url: String,
        outputPath: String,
        headers: Map<String, String>,
    ): String = run(FfmpegCommands.downloadHls(url, outputPath, headers), outputPath)

    private suspend fun run(
        arguments: List<String>,
        outputPath: String,
    ): String {
        val runtime = runtimeProvider()
        val outputFile = File(outputPath)
        outputFile.parentFile?.mkdirs()
        val logFile = File(runtime.tempDir, "ffmpeg-${UUID.randomUUID()}.log")

        val result =
            try {
                executor.execute(runtime, arguments, logFile)
            } finally {
                logFile.delete()
            }

        if (result.exitCode != 0) {
            throw DownloadError.DownloadFailed("ffmpeg failed: ${result.output.takeLast(MAX_ERROR_LENGTH)}")
        }
        if (!outputFile.isFile || outputFile.length() == 0L) {
            throw DownloadError.DownloadFailed("ffmpeg produced no output")
        }
        return outputPath
    }

    private companion object {
        const val MAX_ERROR_LENGTH = 500
    }
}
