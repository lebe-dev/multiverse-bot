package ru.tinyops.android.multiverse.feature.downloader.giphy

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.Downloader
import ru.tinyops.android.multiverse.core.domain.MediaItem
import ru.tinyops.android.multiverse.core.domain.MediaResult
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/** Thrown when a URL does not contain a GIPHY asset id. */
class InvalidGiphyUrlException : Exception("giphy: cannot extract gif id from url")

/** Downloads GIPHY assets as looping animations from the media CDN. */
class GiphyDownloader(
    private val client: OkHttpClient = defaultClient(),
    private val mediaBaseUrl: String = DEFAULT_MEDIA_BASE_URL,
    private val userAgent: String = DEFAULT_USER_AGENT,
    private val tempDirectoryFactory: () -> File = ::createTempDirectory,
) : Downloader {
    override fun supports(platform: Platform): Boolean = platform == Platform.GIPHY

    override suspend fun download(url: String): MediaResult =
        withContext(Dispatchers.IO) {
            try {
                val id =
                    resolveId(url)
                        ?: throw DownloadError.DownloadFailed(
                            "giphy: cannot extract gif id from url",
                            InvalidGiphyUrlException(),
                        )
                val tempDir = tempDirectoryFactory()
                var lastError: Exception? = null
                for (rendition in RENDITIONS) {
                    val mediaUrl = "${mediaBaseUrl.trimEnd('/')}/$id/${rendition.file}"
                    val file = File(tempDir, "animation${rendition.extension}")
                    try {
                        val size = fetch(mediaUrl, file)
                        return@withContext MediaResult(
                            items =
                                listOf(
                                    MediaItem(
                                        type = MediaType.ANIMATION,
                                        filePath = file.path,
                                        size = size,
                                        url = mediaUrl,
                                    ),
                                ),
                            platform = Platform.GIPHY,
                            url = url,
                        )
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        lastError = error
                    }
                }
                tempDir.deleteRecursively()
                throw DownloadError.DownloadFailed("giphy: ${lastError?.message}", lastError)
            } catch (error: CancellationException) {
                throw error
            } catch (error: DownloadError) {
                throw error
            } catch (error: Exception) {
                throw DownloadError.DownloadFailed("giphy: ${error.message}", error)
            }
        }

    private fun resolveId(rawUrl: String): String? {
        var current = rawUrl.trim()
        repeat(MAX_REDIRECT_HOPS) {
            val uri = runCatching { URI(current) }.getOrNull() ?: return null
            if (!uri.host.equals("gph.is", ignoreCase = true)) {
                return GiphyUrl.extractId(current)
            }

            val request = Request.Builder().url(current).header("User-Agent", userAgent).build()
            client.newCall(request).execute().use { response ->
                if (response.code !in 300..399) {
                    return GiphyUrl.extractId(response.request.url.toString())
                }
                val location = response.header("Location") ?: return null
                current = response.request.url.resolve(location)?.toString() ?: return null
            }
        }
        return null
    }

    @Suppress("ThrowsCount")
    private fun fetch(
        mediaUrl: String,
        file: File,
    ): Long {
        val request = Request.Builder().url(mediaUrl).header("User-Agent", userAgent).build()
        client.newCall(request).execute().use { response ->
            if (response.code != 200) {
                throw DownloadError.DownloadFailed("GET $mediaUrl: status ${response.code}")
            }
            val size =
                try {
                    file.outputStream().use { output ->
                        response.body.byteStream().copyToLimited(output, MAX_SIZE)
                    }
                } catch (error: IOException) {
                    file.delete()
                    throw error
                }
            if (size == 0L) {
                file.delete()
                throw DownloadError.DownloadFailed("GET $mediaUrl: empty body")
            }
            return size
        }
    }

    private fun InputStream.copyToLimited(
        output: OutputStream,
        limit: Long,
    ): Long {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val count = read(buffer)
            if (count < 0) {
                break
            }
            total += count
            if (total > limit) {
                throw DownloadError.DownloadFailed("giphy: rendition exceeds $limit bytes")
            }
            output.write(buffer, 0, count)
        }
        return total
    }

    private data class Rendition(
        val file: String,
        val extension: String,
    )

    companion object {
        const val DEFAULT_MEDIA_BASE_URL: String = "https://media.giphy.com/media"

        const val DEFAULT_USER_AGENT: String = "Mozilla/5.0 (compatible; multiverse-bot)"

        private const val MAX_SIZE = 200L * 1024 * 1024

        private const val MAX_REDIRECT_HOPS = 10

        private val RENDITIONS =
            listOf(
                Rendition("giphy.mp4", ".mp4"),
                Rendition("giphy.gif", ".gif"),
            )

        private fun defaultClient(): OkHttpClient =
            OkHttpClient.Builder()
                .followRedirects(false)
                .connectTimeout(30, TimeUnit.SECONDS)
                .callTimeout(2, TimeUnit.MINUTES)
                .build()

        private fun createTempDirectory(): File = Files.createTempDirectory("multiverse-giphy-").toFile()
    }
}
