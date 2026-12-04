package ru.tinyops.android.multiverse.feature.downloader.ytdlp

import kotlinx.coroutines.CancellationException
import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.Downloader
import ru.tinyops.android.multiverse.core.domain.FormatSummary
import ru.tinyops.android.multiverse.core.domain.MediaItem
import ru.tinyops.android.multiverse.core.domain.MediaResult
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.PlatformDetector
import ru.tinyops.android.multiverse.core.domain.Quality
import ru.tinyops.android.multiverse.core.domain.QualityDownloader
import java.io.File
import java.util.UUID

/**
 * Downloads public media through the bundled yt-dlp.
 *
 * Threads is deliberately absent: yt-dlp has no Threads extractor, so it only fails and masks
 * the real error from the Threads backends.
 */
class YtDlpDownloader(
    private val runner: YtDlpProcessRunner,
    private val platformDetector: PlatformDetector,
    private val scratchDirectory: () -> File,
    private val cookieMaterializer: CookieMaterializer? = null,
) : Downloader,
    QualityDownloader {
    override fun supports(platform: Platform): Boolean = platform in SUPPORTED_PLATFORMS

    override suspend fun download(url: String): MediaResult = downloadMedia(url, YtDlpFormat.Video(Quality.default))

    override suspend fun downloadQuality(
        url: String,
        quality: Quality,
    ): MediaResult = downloadMedia(url, YtDlpFormat.Video(quality))

    override suspend fun downloadBest(url: String): MediaResult = downloadMedia(url, YtDlpFormat.Best)

    override suspend fun downloadAudio(url: String): MediaResult = downloadMedia(url, YtDlpFormat.Audio)

    override suspend fun analyzeFormats(url: String): FormatSummary {
        val platform = requireSupported(url)
        val request =
            YtDlpRequest(
                url = normalizeUrl(url),
                options =
                    buildList {
                        add(YtDlpOption("--dump-json"))
                        add(YtDlpOption("--no-playlist"))
                        add(YtDlpOption("--no-warnings"))
                        addAll(cookieOptions(platform))
                    },
            )

        val result = runner.execute(request)
        if (!result.isSuccess) {
            throw YtDlpErrorClassifier.classify(result.errorText)
        }
        return parseFormatsJson(result.stdout)
    }

    /**
     * Downloads the URL with the requested output kind.
     *
     * The returned item lives in a directory owned by the caller: the directory name includes
     * [processId], and removing it after consuming the file is the caller's responsibility.
     */
    suspend fun downloadMedia(
        url: String,
        format: YtDlpFormat,
        processId: String? = null,
        onProgress: YtDlpProgressListener? = null,
    ): MediaResult {
        val platform = requireSupported(url)
        val requestId = processId ?: UUID.randomUUID().toString()
        val workDirectory = File(scratchDirectory(), "ytdlp-${safeName(requestId)}").apply { mkdirs() }
        val metadataFile = File(workDirectory, METADATA_FILE)
        val descriptionFile = File(workDirectory, DESCRIPTION_FILE)
        var produced = false

        try {
            val request =
                YtDlpRequest(
                    url = normalizeUrl(url),
                    options =
                        buildList {
                            add(YtDlpOption("--format", selectorFor(format)))
                            add(YtDlpOption("--output", File(workDirectory, "%(id)s.%(ext)s").absolutePath))
                            add(YtDlpOption("--no-playlist"))
                            add(YtDlpOption("--no-warnings"))
                            if (format != YtDlpFormat.Audio) addAll(subtitleOptions())
                            addAll(cookieOptions(platform))
                        },
                    rawArguments =
                        listOf(
                            "--print-to-file",
                            "after_move:%(title)s",
                            metadataFile.absolutePath,
                            "--print-to-file",
                            "after_move:%(description)s",
                            descriptionFile.absolutePath,
                        ),
                    processId = requestId,
                )

            val result = runner.execute(request, onProgress)
            val mediaFile = findMediaFile(workDirectory)
            // Subtitles are optional, and yt-dlp exits non-zero when only they fail.
            if (!result.isSuccess && mediaFile == null) {
                throw YtDlpErrorClassifier.classify(result.errorText)
            }

            val downloaded =
                mediaFile
                    ?: throw DownloadError.DownloadFailed("yt-dlp produced no file")

            produced = true
            return MediaResult(
                items =
                    listOf(
                        MediaItem(
                            type = if (format == YtDlpFormat.Audio) MediaType.AUDIO else MediaType.VIDEO,
                            filePath = downloaded.absolutePath,
                            size = downloaded.length(),
                            url = url,
                            mimeType = mimeTypeOf(downloaded.name),
                            subtitlePaths =
                                if (format == YtDlpFormat.Audio) {
                                    emptyList()
                                } else {
                                    findSubtitleFiles(workDirectory).map { it.absolutePath }
                                },
                        ),
                    ),
                title = readTitle(metadataFile),
                description = readDescription(descriptionFile),
                platform = platform,
                url = url,
            )
        } finally {
            if (!produced) {
                workDirectory.deleteRecursively()
            }
        }
    }

    /** Stops the yt-dlp process started with the given id. */
    fun cancel(processId: String): Boolean = runner.cancel(processId)

    private fun requireSupported(url: String): Platform {
        val platform = platformDetector.detect(url)
        if (!supports(platform)) {
            throw DownloadError.UnsupportedPlatform("yt-dlp does not handle ${platform.key}")
        }
        return platform
    }

    /** Requests Russian and English subtitles, including automatic captions. */
    private fun subtitleOptions(): List<YtDlpOption> =
        listOf(
            YtDlpOption("--write-subs"),
            YtDlpOption("--write-auto-subs"),
            YtDlpOption("--sub-langs", SUBTITLE_LANGUAGES),
            YtDlpOption("--sub-format", "vtt/best"),
            YtDlpOption("--convert-subs", "vtt"),
        )

    private suspend fun cookieOptions(platform: Platform): List<YtDlpOption> {
        val materializer = cookieMaterializer ?: return emptyList()
        val cookieFile =
            try {
                materializer.materialize(platform)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            } ?: return emptyList()
        return listOf(YtDlpOption("--cookies", cookieFile.absolutePath))
    }

    private fun findMediaFile(directory: File): File? =
        directory
            .listFiles()
            ?.filter { it.isFile && it.length() > 0 && it.extension.lowercase() in MEDIA_EXTENSIONS }
            ?.maxByOrNull { it.length() }

    private fun findSubtitleFiles(directory: File): List<File> =
        directory
            .listFiles()
            ?.filter { it.isFile && it.length() > 0 && it.extension.lowercase() in SUBTITLE_EXTENSIONS }
            ?.sortedWith(compareBy({ subtitleLanguageRank(it) }, { it.name }))
            ?.take(MAX_SUBTITLE_TRACKS)
            .orEmpty()

    /** Prefers the usual Russian and English tags over less common variations. */
    private fun subtitleLanguageRank(file: File): Int {
        val language = subtitleLanguage(file).orEmpty()
        return when {
            language.equals("ru", ignoreCase = true) -> 0
            language.startsWith("ru", ignoreCase = true) -> 1
            language.equals("en", ignoreCase = true) -> 2
            language.startsWith("en", ignoreCase = true) -> 3
            else -> 4
        }
    }

    private fun subtitleLanguage(file: File): String? =
        file.nameWithoutExtension
            .substringAfterLast('.', "")
            .takeIf { LANGUAGE_TAG.matches(it) }

    private fun readTitle(metadataFile: File): String =
        runCatching { metadataFile.readText().trim() }
            .getOrDefault("")
            .lineSequence()
            .firstOrNull()
            .orEmpty()
            .takeUnless { it == NA_VALUE }
            .orEmpty()

    private fun readDescription(metadataFile: File): String =
        runCatching { metadataFile.readText().trim() }
            .getOrDefault("")
            .takeUnless { it == NA_VALUE }
            .orEmpty()

    private fun safeName(value: String): String = value.replace(NON_SAFE_NAME, "_")

    private fun mimeTypeOf(fileName: String): String = MIME_TYPES[File(fileName).extension.lowercase()] ?: "video/mp4"

    private companion object {
        val SUPPORTED_PLATFORMS =
            setOf(Platform.YOUTUBE, Platform.INSTAGRAM, Platform.TWITTER, Platform.REDDIT)

        val MEDIA_EXTENSIONS =
            setOf("mp4", "m4v", "mkv", "webm", "m4a", "mp3", "opus", "aac", "ogg", "flv", "mov", "3gp", "ts")

        val SUBTITLE_EXTENSIONS = setOf("vtt", "srt", "ass", "ssa")

        const val SUBTITLE_LANGUAGES = "ru.*,en.*"
        const val MAX_SUBTITLE_TRACKS = 6
        val LANGUAGE_TAG = Regex("[A-Za-z]{2,3}(?:-[A-Za-z0-9]+)?")

        val MIME_TYPES =
            mapOf(
                "mp4" to "video/mp4",
                "m4v" to "video/x-m4v",
                "mkv" to "video/x-matroska",
                "webm" to "video/webm",
                "mov" to "video/quicktime",
                "flv" to "video/x-flv",
                "3gp" to "video/3gpp",
                "ts" to "video/mp2t",
                "m4a" to "audio/mp4",
                "mp3" to "audio/mpeg",
                "opus" to "audio/opus",
                "aac" to "audio/aac",
                "ogg" to "audio/ogg",
            )

        val NON_SAFE_NAME = Regex("[^A-Za-z0-9._-]")

        const val METADATA_FILE = "metadata.txt"
        const val DESCRIPTION_FILE = "description.txt"
        const val NA_VALUE = "NA"
    }
}
