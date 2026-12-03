package ru.tinyops.android.multiverse.feature.downloader.ytdlp

import ru.tinyops.android.multiverse.core.domain.Quality

/** A single yt-dlp command line option with an optional value. */
data class YtDlpOption(
    val name: String,
    val value: String? = null,
)

/** A yt-dlp invocation. */
data class YtDlpRequest(
    val url: String,
    val options: List<YtDlpOption> = emptyList(),
    /** Tokens appended after the options, for flags that take several values. */
    val rawArguments: List<String> = emptyList(),
    /** Id used to cancel the running process, null to make the run uncancellable. */
    val processId: String? = null,
)

/** Outcome of a yt-dlp run. */
data class YtDlpResult(
    val stdout: String,
    val stderr: String,
    val exitCode: Int,
) {
    val isSuccess: Boolean
        get() = exitCode == 0

    /** Text used for error classification. */
    val errorText: String
        get() = stderr.ifBlank { stdout }
}

/** Receives download progress from yt-dlp. */
fun interface YtDlpProgressListener {
    fun onProgress(
        progress: Float,
        etaSeconds: Long,
        line: String,
    )
}

/** Runs yt-dlp commands. The Android implementation wraps the bundled interpreter. */
interface YtDlpProcessRunner {
    suspend fun execute(
        request: YtDlpRequest,
        onProgress: YtDlpProgressListener? = null,
    ): YtDlpResult

    /** Stops a running process started with the given id. Returns false when it is not running. */
    fun cancel(processId: String): Boolean
}

/** Output kind requested from yt-dlp. */
sealed interface YtDlpFormat {
    data class Video(val quality: Quality) : YtDlpFormat

    data object Best : YtDlpFormat

    data object Audio : YtDlpFormat
}
