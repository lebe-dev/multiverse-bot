package ru.tinyops.android.multiverse.feature.downloader.lovethreads

import kotlinx.coroutines.CancellationException
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.MediaItem
import ru.tinyops.android.multiverse.core.domain.MediaResult
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.network.HttpEngine
import ru.tinyops.android.multiverse.core.network.HttpRequest
import ru.tinyops.android.multiverse.core.network.HttpRequestBody
import ru.tinyops.android.multiverse.feature.downloader.composite.MediaDownloader
import ru.tinyops.android.multiverse.feature.downloader.threadsurl.ThreadsUrl
import ru.tinyops.android.multiverse.feature.downloader.threadsurl.ThreadsUrlCanonicalizer
import java.io.File
import java.io.IOException

/**
 * Downloads Threads posts through the lovethreads.net proxy service.
 *
 * The service rejects /share/ links and app-style root links, so the URL is
 * canonicalized before it is submitted.
 */
class LoveThreadsDownloader(
    private val engine: HttpEngine,
    private val workDir: File,
    private val canonicalizer: ThreadsUrlCanonicalizer = ThreadsUrlCanonicalizer(),
    private val apiUrl: String = DEFAULT_API_URL,
) : MediaDownloader {
    override fun supports(platform: Platform): Boolean = platform == Platform.THREADS

    override suspend fun download(url: String): MediaResult = downloadMedia(url)

    override suspend fun downloadMedia(url: String): MediaResult {
        val postUrl = canonicalize(url)
        val urls = extractVideoUrls(postUrl)
        val items =
            urls.mapIndexed { index, videoUrl ->
                val target = File(workDir, "lovethreads-$index.mp4")
                val size =
                    try {
                        engine.download(HttpRequest(videoUrl), target)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: IOException) {
                        throw DownloadError.DownloadFailed("lovethreads.net: download video: ${error.message}", error)
                    }
                MediaItem(
                    type = MediaType.VIDEO,
                    filePath = target.absolutePath,
                    size = size,
                    url = videoUrl,
                    mimeType = "video/mp4",
                )
            }
        return MediaResult(
            items = items,
            platform = Platform.THREADS,
            url = url,
        )
    }

    private suspend fun canonicalize(url: String): String =
        try {
            canonicalizer.resolve(url)
        } catch (error: CancellationException) {
            throw error
        } catch (error: DownloadError.RateLimited) {
            if (ThreadsUrl.isShareLink(url)) url else throw error
        } catch (error: DownloadError.DownloadFailed) {
            if (ThreadsUrl.isShareLink(url)) url else throw error
        } catch (error: DownloadError) {
            throw error
        } catch (error: Exception) {
            if (ThreadsUrl.isShareLink(url)) {
                url
            } else {
                throw DownloadError.DownloadFailed("resolve threads URL: ${error.message}", error)
            }
        }

    private suspend fun extractVideoUrls(postUrl: String): List<String> {
        val form =
            HttpRequestBody.Form(
                mapOf(
                    "q" to postUrl,
                    "t" to "media",
                    "lang" to "en",
                ),
            )
        val response =
            try {
                engine.execute(
                    HttpRequest(
                        url = apiUrl,
                        method = "POST",
                        headers =
                            mapOf(
                                "Content-Type" to form.contentType,
                                "Origin" to "https://lovethreads.net",
                                "Referer" to "https://lovethreads.net/en",
                                "X-Requested-With" to "XMLHttpRequest",
                            ),
                        body = form,
                    ),
                )
            } catch (error: Throwable) {
                throw error.toDownloadError("request to lovethreads.net")
            }
        if (response.statusCode != 200) {
            throw DownloadError.DownloadFailed("lovethreads.net returned status ${response.statusCode}")
        }
        return LoveThreadsResponse.parse(response.bodyText())
    }

    companion object {
        const val DEFAULT_API_URL: String = "https://lovethreads.net/api/ajaxSearch"
    }
}

private fun Throwable.toDownloadError(prefix: String): DownloadError =
    when (this) {
        is DownloadError -> this
        is CancellationException -> throw this
        else -> DownloadError.DownloadFailed("$prefix: $message", this)
    }
