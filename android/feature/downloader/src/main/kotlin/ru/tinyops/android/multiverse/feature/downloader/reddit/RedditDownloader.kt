package ru.tinyops.android.multiverse.feature.downloader.reddit

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.Downloader
import ru.tinyops.android.multiverse.core.domain.MediaItem
import ru.tinyops.android.multiverse.core.domain.MediaProcessor
import ru.tinyops.android.multiverse.core.domain.MediaResult
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/**
 * Downloads Reddit videos, GIFs, and image galleries.
 *
 * The comments JSON is the primary source. When Reddit walls it, the embed page
 * is parsed instead; its progressive MP4 renditions need no muxing. DASH and
 * HLS manifests are parsed for direct v.redd.it links and older posts.
 */
class RedditDownloader(
    private val cookieMaterializer: CookieMaterializer,
    private val mediaProcessor: MediaProcessor,
    private val userAgent: String = AppSettings.DEFAULT_BROWSER_USER_AGENT,
    apiClient: OkHttpClient = defaultApiClient(),
    cdnClient: OkHttpClient = defaultCdnClient(),
    apiHosts: List<String> = DEFAULT_API_HOSTS,
    vRedditBase: String = DEFAULT_VREDDIT_BASE,
    embedBase: String = DEFAULT_EMBED_BASE,
    private val tempDirectoryFactory: () -> File = ::createTempDirectory,
) : Downloader {
    private val client =
        RedditClient(
            apiClient = apiClient,
            cdnClient = cdnClient,
            userAgent = userAgent,
            cookieMaterializer = cookieMaterializer,
            apiHosts = apiHosts,
            vRedditBase = vRedditBase,
            embedBase = embedBase,
        )

    override fun supports(platform: Platform): Boolean = platform == Platform.REDDIT

    override suspend fun download(url: String): MediaResult =
        withContext(Dispatchers.IO) {
            try {
                when (val media = client.extract(url)) {
                    is ExtractedMedia.Video -> downloadVideo(url, media)
                    is ExtractedMedia.Items -> downloadItems(url, media)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: DownloadError) {
                throw error
            } catch (error: Exception) {
                throw DownloadError.DownloadFailed("reddit: ${error.message}", error)
            }
        }

    private suspend fun downloadVideo(
        sourceUrl: String,
        media: ExtractedMedia.Video,
    ): MediaResult {
        val type = if (media.video.isGif) MediaType.ANIMATION else MediaType.VIDEO
        val tempDir = tempDirectoryFactory()
        val output = File(tempDir, "video.mp4")

        if (media.video.dashUrl.isNotEmpty()) {
            val dash = attempt { downloadFromDash(media.video.dashUrl, tempDir, output) }
            if (dash != null) {
                return videoResult(sourceUrl, media.title, media.description, type, dash, media.video.dashUrl)
            }
        }

        if (media.video.hlsUrl.isNotEmpty()) {
            val hls =
                attempt {
                    mediaProcessor.downloadHls(
                        media.video.hlsUrl,
                        output.path,
                        mapOf("User-Agent" to userAgent),
                    )
                }
            if (hls != null && output.length() > 0) {
                return videoResult(sourceUrl, media.title, media.description, type, output.path, media.video.hlsUrl)
            }
        }

        if (media.video.fallbackUrl.isNotEmpty()) {
            val size = attempt { client.downloadToPath(media.video.fallbackUrl, output) }
            if (size != null) {
                return videoResult(
                    sourceUrl = sourceUrl,
                    title = media.title,
                    description = media.description,
                    type = type,
                    filePath = output.path,
                    mediaUrl = media.video.fallbackUrl,
                )
            }
        }

        tempDir.deleteRecursively()
        throw DownloadError.DownloadFailed("reddit: all video stream attempts failed")
    }

    private suspend fun downloadFromDash(
        dashUrl: String,
        tempDir: File,
        output: File,
    ): String {
        val streams = RedditDash.parse(client.fetchManifest(dashUrl), dashUrl, DEFAULT_MAX_VIDEO_RES)
        val videoFile = File(tempDir, "track_video.mp4")
        client.downloadToPath(streams.videoUrl, videoFile)

        val audioFile =
            streams.audioUrl?.let { audioUrl ->
                val candidate = File(tempDir, "track_audio.mp4")
                attempt { client.downloadToPath(audioUrl, candidate) }?.let { candidate }
            }

        if (audioFile != null) {
            try {
                val muxed = attempt { mediaProcessor.mux(videoFile.path, audioFile.path, output.path) }
                if (muxed == null) {
                    throw DownloadError.DownloadFailed("reddit: mux video and audio failed")
                }
                return output.path
            } finally {
                videoFile.delete()
                audioFile.delete()
            }
        }

        if (!videoFile.renameTo(output)) {
            videoFile.copyTo(output, overwrite = true)
            videoFile.delete()
        }
        return output.path
    }

    private suspend fun downloadItems(
        sourceUrl: String,
        media: ExtractedMedia.Items,
    ): MediaResult {
        val tempDir = tempDirectoryFactory()
        val downloaded = mutableListOf<MediaItem>()

        media.items.forEachIndexed { index, item ->
            val extension = item.ext.ifEmpty { ".jpg" }
            val file = File(tempDir, "item_$index$extension")
            val size = attempt { client.downloadToPath(item.url, file) } ?: return@forEachIndexed
            downloaded += MediaItem(type = item.type, filePath = file.path, size = size, url = item.url)
        }

        if (downloaded.isEmpty()) {
            tempDir.deleteRecursively()
            throw DownloadError.DownloadFailed("reddit: all media items failed to download")
        }
        return MediaResult(
            items = downloaded,
            title = media.title,
            description = media.description,
            platform = Platform.REDDIT,
            url = sourceUrl,
        )
    }

    private fun videoResult(
        sourceUrl: String,
        title: String,
        description: String,
        type: MediaType,
        filePath: String,
        mediaUrl: String,
    ): MediaResult =
        MediaResult(
            items = listOf(MediaItem(type = type, filePath = filePath, size = File(filePath).length(), url = mediaUrl)),
            title = title,
            description = description,
            platform = Platform.REDDIT,
            url = sourceUrl,
        )

    private suspend inline fun <T> attempt(block: suspend () -> T): T? =
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }

    companion object {
        const val DEFAULT_VREDDIT_BASE: String = "https://v.redd.it"
        const val DEFAULT_EMBED_BASE: String = "https://embed.reddit.com"

        val DEFAULT_API_HOSTS: List<String> = listOf("https://www.reddit.com", "https://old.reddit.com")

        internal fun defaultApiClient(): OkHttpClient =
            OkHttpClient.Builder()
                .followRedirects(false)
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()

        internal fun defaultCdnClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .callTimeout(10, TimeUnit.MINUTES)
                .build()

        private fun createTempDirectory(): File = Files.createTempDirectory("multiverse-reddit-").toFile()
    }
}
