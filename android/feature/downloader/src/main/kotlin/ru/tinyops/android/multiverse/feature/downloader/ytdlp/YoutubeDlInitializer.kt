package ru.tinyops.android.multiverse.feature.downloader.ytdlp

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.tinyops.android.multiverse.feature.downloader.probe.FfmpegRuntime
import java.io.File

/** Package update channels exposed by the bundled runtime. */
enum class YtDlpUpdateChannel {
    STABLE,
    NIGHTLY,
}

/** Result of a package update. */
enum class YtDlpUpdateStatus {
    UPDATED,
    ALREADY_UP_TO_DATE,
}

/**
 * Initializes the bundled yt-dlp and ffmpeg files once per process.
 *
 * Initialization unpacks the Python distribution and the ffmpeg libraries into the app's no-backup
 * directory, so it is kept off the main thread and guarded by a mutex.
 */
class YoutubeDlInitializer(private val context: Context) {
    private val initMutex = Mutex()

    @Volatile
    private var ready = false

    suspend fun ensureReady() {
        if (ready) return
        initMutex.withLock {
            if (ready) return@withLock
            withContext(Dispatchers.IO) {
                refreshBundledYoutubeDl()
                FFmpeg.getInstance().init(context)
                YoutubeDL.getInstance().init(context)
            }
            ready = true
        }
    }

    /**
     * Drops the extracted yt-dlp binary when the bundled package version changes.
     *
     * The library only copies its raw asset when the binary is missing, so an app update would
     * otherwise keep the version extracted by the previous release.
     */
    private fun refreshBundledYoutubeDl() {
        val marker = File(context.noBackupFilesDir, BUNDLED_VERSION_MARKER)
        if (marker.takeIf { it.isFile }?.readText()?.trim() == BUNDLED_YTDLP_VERSION) return
        File(context.noBackupFilesDir, YTDLP_DIRECTORY).deleteRecursively()
        marker.parentFile?.mkdirs()
        marker.writeText(BUNDLED_YTDLP_VERSION)
    }

    /** Paths and environment needed to run the bundled ffmpeg binary. */
    suspend fun ffmpegRuntime(): FfmpegRuntime {
        ensureReady()
        val nativeLibraryDirectory = File(context.applicationInfo.nativeLibraryDir)
        val packagesDirectory = File(context.noBackupFilesDir, PACKAGES_DIRECTORY)
        val libraryPath =
            PACKAGE_DIRECTORIES.joinToString(separator = ":") {
                File(packagesDirectory, "$it/usr/lib").absolutePath
            } + ":" + SYSTEM_LIBRARY_PATH

        return FfmpegRuntime(
            binaryPath = File(nativeLibraryDirectory, FFMPEG_BINARY).absolutePath,
            libraryPath = libraryPath,
            tempDir = context.cacheDir.absolutePath,
        )
    }

    /** Current yt-dlp version, read from the runtime itself. */
    suspend fun getVersion(): String {
        ensureReady()
        val live =
            try {
                withContext(Dispatchers.IO) {
                    val response =
                        YoutubeDL.getInstance().execute(
                            YoutubeDLRequest(emptyList()).addCommands(listOf("--version")),
                        )
                    response.out.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        return live
            ?: YoutubeDL.getInstance().version(context)?.takeIf { it.isNotBlank() }
            ?: UNKNOWN_VERSION
    }

    /** Downloads and installs the latest yt-dlp package for the given channel. */
    suspend fun updateYoutubeDl(channel: YtDlpUpdateChannel): YtDlpUpdateStatus {
        ensureReady()
        return withContext(Dispatchers.IO) {
            val status =
                YoutubeDL.getInstance().updateYoutubeDL(
                    context,
                    if (channel == YtDlpUpdateChannel.STABLE) {
                        YoutubeDL.UpdateChannel.STABLE
                    } else {
                        YoutubeDL.UpdateChannel.NIGHTLY
                    },
                )
            when (status) {
                YoutubeDL.UpdateStatus.DONE -> YtDlpUpdateStatus.UPDATED
                else -> YtDlpUpdateStatus.ALREADY_UP_TO_DATE
            }
        }
    }

    private companion object {
        const val PACKAGES_DIRECTORY = "youtubedl-android/packages"
        const val YTDLP_DIRECTORY = "youtubedl-android/yt-dlp"
        const val BUNDLED_VERSION_MARKER = "youtubedl-android/bundled-ytdlp-version"
        const val FFMPEG_BINARY = "libffmpeg.so"
        const val SYSTEM_LIBRARY_PATH = "/usr/lib"
        const val UNKNOWN_VERSION = "unknown"
        val PACKAGE_DIRECTORIES = listOf("python", "ffmpeg", "aria2c")
    }
}

/** Version of the raw yt-dlp package shipped in the APK. */
internal const val BUNDLED_YTDLP_VERSION = "2026.11.23"

/** Runs yt-dlp commands on the bundled interpreter. */
class YoutubeDlProcessRunner(private val initializer: YoutubeDlInitializer) : YtDlpProcessRunner {
    override suspend fun execute(
        request: YtDlpRequest,
        onProgress: YtDlpProgressListener?,
    ): YtDlpResult {
        initializer.ensureReady()
        return withContext(Dispatchers.IO) {
            val youtubeDlRequest = YoutubeDLRequest(request.url)
            request.options.forEach { option ->
                if (option.value == null) {
                    youtubeDlRequest.addOption(option.name)
                } else {
                    youtubeDlRequest.addOption(option.name, option.value)
                }
            }
            if (request.rawArguments.isNotEmpty()) {
                youtubeDlRequest.addCommands(request.rawArguments)
            }

            try {
                val response =
                    YoutubeDL.getInstance().execute(youtubeDlRequest, request.processId) { progress, eta, line ->
                        onProgress?.onProgress(progress, eta, line)
                    }
                YtDlpResult(stdout = response.out, stderr = response.err, exitCode = response.exitCode)
            } catch (canceled: YoutubeDL.CanceledException) {
                throw CancellationException("yt-dlp process cancelled").apply { initCause(canceled) }
            } catch (failure: YoutubeDLException) {
                YtDlpResult(stdout = "", stderr = failure.message.orEmpty(), exitCode = EXIT_FAILURE)
            }
        }
    }

    override fun cancel(processId: String): Boolean = YoutubeDL.getInstance().destroyProcessById(processId)

    private companion object {
        const val EXIT_FAILURE = 1
    }
}
