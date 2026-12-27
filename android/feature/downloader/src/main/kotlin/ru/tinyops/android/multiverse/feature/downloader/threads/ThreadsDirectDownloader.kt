package ru.tinyops.android.multiverse.feature.downloader.threads

import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.MediaItem
import ru.tinyops.android.multiverse.core.domain.MediaResult
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.network.HttpEngine
import ru.tinyops.android.multiverse.core.network.HttpRequest
import ru.tinyops.android.multiverse.feature.downloader.composite.MediaDownloader
import ru.tinyops.android.multiverse.feature.downloader.threadsurl.ThreadsUrl
import ru.tinyops.android.multiverse.feature.downloader.threadsurl.ThreadsUrlCanonicalizer
import java.io.File

/**
 * Downloads Threads posts by scraping the public post page.
 *
 * The page is fetched with a Chrome User-Agent over the provided engine, which
 * should be Cronet when available so that Meta sees a Chrome TLS fingerprint.
 * The embed page is the fallback when the SSR payload carries no media.
 */
class ThreadsDirectDownloader(
    private val engine: HttpEngine,
    private val workDir: File,
    private val canonicalizer: ThreadsUrlCanonicalizer = ThreadsUrlCanonicalizer(),
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val linkedDownloader: (suspend (String) -> MediaResult)? = null,
) : MediaDownloader {
    override fun supports(platform: Platform): Boolean = platform == Platform.THREADS

    override suspend fun download(url: String): MediaResult = downloadMedia(url)

    override suspend fun downloadMedia(url: String): MediaResult {
        val postUrl = canonicalize(url)
        return when (val extracted = extractPost(postUrl)) {
            is ExtractedPost.Direct -> {
                val items = extracted.media.sources.mapIndexed { index, source -> downloadSource(source, index) }
                MediaResult(
                    items = items,
                    title = extracted.media.caption,
                    description = extracted.media.caption,
                    platform = Platform.THREADS,
                    url = url,
                )
            }
            is ExtractedPost.Linked -> {
                val delegate =
                    linkedDownloader
                        ?: throw DownloadError.NoMedia("threads: post links to external media: ${extracted.url}")
                delegate(extracted.url).copy(platform = Platform.THREADS, url = url)
            }
        }
    }

    private suspend fun canonicalize(url: String): String =
        try {
            canonicalizer.resolve(url)
        } catch (error: DownloadError) {
            throw error
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            throw DownloadError.DownloadFailed("threads: resolve URL: ${error.message}", error)
        }

    private suspend fun extractPost(postUrl: String): ExtractedPost {
        val mainError =
            try {
                return ExtractedPost.Direct(fetchPostMedia(postUrl))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                error.toDownloadError("threads: fetch page")
            }

        return fetchEmbedMedia(postUrl) ?: throw mainError
    }

    @Suppress("SwallowedException")
    private suspend fun fetchEmbedMedia(postUrl: String): ExtractedPost? =
        try {
            val html = fetchPage(embedUrl(postUrl))
            val sources = runCatching { ThreadsSsrParser.parseEmbed(html) }.getOrNull()
            when {
                sources != null -> ExtractedPost.Direct(ThreadsPostMedia(sources))
                linkedDownloader != null -> ThreadsSsrParser.parseEmbedLinkedUrl(html)?.let(ExtractedPost::Linked)
                else -> null
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ignored: Throwable) {
            null
        }

    private sealed interface ExtractedPost {
        data class Direct(
            val media: ThreadsPostMedia,
        ) : ExtractedPost

        data class Linked(
            val url: String,
        ) : ExtractedPost
    }

    private suspend fun fetchPostMedia(postUrl: String): ThreadsPostMedia =
        ThreadsSsrParser.parsePost(fetchPage(pageUrl(postUrl)), ThreadsUrl.shortcode(postUrl))

    private suspend fun fetchPage(pageUrl: String): String {
        val response = engine.execute(HttpRequest(url = pageUrl, headers = pageHeaders()))
        val finalUrl = response.finalUrl.toHttpUrlOrNull()
        val reason = finalUrl?.queryParameter("error")
        if (!reason.isNullOrEmpty()) {
            throw DownloadError.ContentUnavailable(
                "threads: post is deleted, private, or requires login: $reason",
            )
        }
        if (response.statusCode != 200) {
            throw DownloadError.DownloadFailed("threads: unexpected status ${response.statusCode}")
        }
        return response.bodyText()
    }

    private suspend fun downloadSource(
        source: ThreadsMediaSource,
        index: Int,
    ): MediaItem {
        val extension = if (source.type == MediaType.PHOTO) "jpg" else "mp4"
        val target = File(workDir, "threads-$index.$extension")
        val size =
            try {
                engine.download(HttpRequest(source.url), target)
            } catch (error: Throwable) {
                throw error.toDownloadError("threads: download media")
            }
        return MediaItem(
            type = source.type,
            filePath = target.absolutePath,
            size = size,
            url = source.url,
            mimeType = if (source.type == MediaType.PHOTO) "image/jpeg" else "video/mp4",
            width = source.width,
            height = source.height,
        )
    }

    private fun pageUrl(postUrl: String): String {
        val parsed = postUrl.toHttpUrl()
        return buildString {
            append(baseUrl.trimEnd('/'))
            append(parsed.encodedPath)
            parsed.encodedQuery?.takeIf { it.isNotEmpty() }?.let { append('?').append(it) }
        }
    }

    private fun embedUrl(postUrl: String): String {
        val parsed = postUrl.toHttpUrl()
        return buildString {
            append(baseUrl.trimEnd('/'))
            append(parsed.encodedPath.trimEnd('/'))
            append("/embed")
            parsed.encodedQuery?.takeIf { it.isNotEmpty() }?.let { append('?').append(it) }
        }
    }

    private fun pageHeaders(): Map<String, String> =
        mapOf(
            "User-Agent" to engine.userAgent,
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "en-US,en;q=0.9",
            "Sec-Fetch-Mode" to "navigate",
            "Sec-Fetch-Site" to "none",
            "Sec-Fetch-Dest" to "document",
            "Sec-Fetch-User" to "?1",
        )

    companion object {
        const val DEFAULT_BASE_URL: String = "https://www.threads.com"
    }
}

private fun Throwable.toDownloadError(prefix: String): DownloadError =
    when (this) {
        is DownloadError -> this
        is CancellationException -> throw this
        else -> DownloadError.DownloadFailed("$prefix: $message", this)
    }
