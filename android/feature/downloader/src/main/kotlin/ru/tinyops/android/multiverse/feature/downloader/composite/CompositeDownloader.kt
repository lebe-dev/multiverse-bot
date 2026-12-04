package ru.tinyops.android.multiverse.feature.downloader.composite

import kotlinx.coroutines.CancellationException
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.Downloader
import ru.tinyops.android.multiverse.core.domain.MediaResult
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.PlatformDetector

/**
 * Optional multi-item download capability for backends that separate album
 * downloads from the generic [Downloader.download] path.
 */
interface MediaDownloader : Downloader {
    /** Downloads every media item, or throws [DownloadError.NotImplemented] to use [download]. */
    suspend fun downloadMedia(url: String): MediaResult
}

/**
 * Tries every backend that supports the detected platform, in registration order.
 *
 * A failed backend never stops the fan-out. The combined error lists every backend
 * failure and keeps the class of the first definitive answer about the content
 * ([DownloadError.ContentUnavailable] or [DownloadError.NoMedia]), then of a
 * [DownloadError.RateLimited] answer, or of the last backend otherwise.
 */
class CompositeDownloader(
    private val detector: PlatformDetector,
    private val backends: List<Downloader>,
) : Downloader {
    constructor(detector: PlatformDetector, vararg backends: Downloader) : this(detector, backends.toList())

    override fun supports(platform: Platform): Boolean = backends.any { it.supports(platform) }

    override suspend fun download(url: String): MediaResult = download(url, detector.detect(url))

    /** Downloads [url] from the first backend that supports [platform]. */
    suspend fun download(
        url: String,
        platform: Platform,
    ): MediaResult {
        val failures = BackendFailures()
        for (backend in backends) {
            if (!backend.supports(platform)) {
                continue
            }
            val name = backendName(backend)
            try {
                return downloadFrom(backend, url, platform)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                failures.add(name, error)
            }
        }
        throw failures.error() ?: DownloadError.UnsupportedPlatform()
    }

    private suspend fun downloadFrom(
        backend: Downloader,
        url: String,
        platform: Platform,
    ): MediaResult {
        if (backend is MediaDownloader) {
            try {
                return backend.downloadMedia(url)
            } catch (ignored: DownloadError.NotImplemented) {
                return backend.download(url).copy(platform = platform, url = url)
            }
        }
        return backend.download(url)
    }

    private fun backendName(backend: Downloader): String =
        backend.javaClass.simpleName.ifEmpty { backend::class.qualifiedName ?: "backend" }
}

private class BackendFailures {
    private val messages = mutableListOf<String>()
    private var last: Exception? = null
    private var definitive: DownloadError? = null
    private var rateLimited: DownloadError? = null

    fun add(
        backend: String,
        error: Exception,
    ) {
        last = error
        messages += "$backend: ${error.message ?: error.javaClass.simpleName}"
        if (error is DownloadError) {
            when {
                definitive == null && error.isExpected -> definitive = error
                rateLimited == null && error is DownloadError.RateLimited -> rateLimited = error
            }
        }
    }

    fun error(): DownloadError? {
        val deciding = definitive ?: rateLimited ?: last ?: return null
        val message = messages.joinToString("; ")
        return when (deciding) {
            is DownloadError.ContentUnavailable -> DownloadError.ContentUnavailable(message, deciding)
            is DownloadError.NoMedia -> DownloadError.NoMedia(message, deciding)
            is DownloadError.UnsupportedPlatform -> DownloadError.UnsupportedPlatform(message, deciding)
            is DownloadError.NotImplemented -> DownloadError.NotImplemented(message, deciding)
            is DownloadError.RateLimited -> DownloadError.RateLimited(message, deciding)
            is DownloadError.DownloadFailed -> DownloadError.DownloadFailed(message, deciding)
            else -> DownloadError.DownloadFailed(message, deciding)
        }
    }
}
