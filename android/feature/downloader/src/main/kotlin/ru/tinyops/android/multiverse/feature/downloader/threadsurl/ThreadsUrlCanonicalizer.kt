package ru.tinyops.android.multiverse.feature.downloader.threadsurl

import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl.Companion.toHttpUrl
import ru.tinyops.android.multiverse.core.domain.DownloadError

/**
 * Canonicalizes Threads links, following the redirect chain of /share/ links.
 *
 * Meta may bounce the post URL on to its invalid post page when the post is
 * deleted, private, or viewable only to logged-in users. Every hop is inspected
 * and the chain is abandoned as soon as one of them canonicalizes, so the post
 * URL from the middle of the chain is still used.
 */
class ThreadsUrlCanonicalizer(
    private val transport: ThreadsHttpTransport = OkHttpThreadsHttpTransport(),
    private val userAgent: String = ThreadsUrl.DEFAULT_USER_AGENT,
    private val maxRedirects: Int = ThreadsUrl.MAX_REDIRECTS,
) {
    /** Canonicalizes a URL that does not need redirect resolution. */
    fun canonical(rawUrl: String): String = ThreadsUrl.canonical(rawUrl)

    /** Canonicalizes [rawUrl], following the redirect chain of /share/ links. */
    suspend fun resolve(rawUrl: String): String =
        if (ThreadsUrl.isShareLink(rawUrl)) {
            canonicalFromHops(rawUrl, followRedirects(rawUrl))
        } else {
            ThreadsUrl.canonical(rawUrl)
        }

    private fun canonicalFromHops(
        rawUrl: String,
        visited: List<String>,
    ): String {
        var unavailable = false
        var lastError: DownloadError? = null
        for (visitedUrl in visited) {
            try {
                return ThreadsUrl.canonical(visitedUrl)
            } catch (error: DownloadError.ContentUnavailable) {
                unavailable = true
                lastError = error
            } catch (error: DownloadError) {
                lastError = error
            }
        }
        throw resolvedFailure(rawUrl, visited, unavailable, lastError)
    }

    private fun resolvedFailure(
        rawUrl: String,
        visited: List<String>,
        unavailable: Boolean,
        lastError: DownloadError?,
    ): DownloadError =
        if (unavailable) {
            DownloadError.ContentUnavailable(
                "threads: post is deleted, private, or requires login: $rawUrl",
                lastError,
            )
        } else {
            val resolvedTo = visited.lastOrNull() ?: rawUrl
            val fallback = lastError ?: DownloadError.UnsupportedPlatform("threads: unsupported URL")
            fallback.withMessage("threads: share link resolved to \"$resolvedTo\": ${fallback.message}")
        }

    private suspend fun followRedirects(rawUrl: String): List<String> {
        val visited = mutableListOf<String>()
        var current = rawUrl

        repeat(maxRedirects) {
            val response = fetch(current)
            val location = response.location
            if (response.statusCode !in REDIRECT_STATUS_CODES || location.isNullOrEmpty()) {
                if (visited.isEmpty()) {
                    visited += current
                }
                return visited
            }

            val next =
                current.toHttpUrl().resolve(location)?.toString()
                    ?: throw DownloadError.DownloadFailed("threads: invalid redirect location: $location")
            visited += next
            if (canBeCanonicalized(next)) {
                return visited
            }
            current = next
        }

        throw DownloadError.DownloadFailed("threads: stopped after too many redirects")
    }

    private suspend fun fetch(url: String): ThreadsHttpResponse =
        try {
            transport.get(url, browserHeaders())
        } catch (error: Exception) {
            throw error.asDownloadError()
        }

    private fun Exception.asDownloadError(): DownloadError =
        when (this) {
            is CancellationException -> throw this
            is DownloadError -> this
            else ->
                DownloadError.DownloadFailed(
                    "threads: resolve share link: ${message ?: javaClass.simpleName}",
                    this,
                )
        }

    private fun canBeCanonicalized(url: String): Boolean =
        try {
            ThreadsUrl.canonical(url)
            true
        } catch (ignored: DownloadError) {
            false
        }

    private fun browserHeaders(): Map<String, String> =
        mapOf(
            "User-Agent" to userAgent,
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "en-US,en;q=0.9",
            "Sec-Fetch-Mode" to "navigate",
            "Sec-Fetch-Site" to "none",
            "Sec-Fetch-Dest" to "document",
            "Sec-Fetch-User" to "?1",
        )

    private fun DownloadError.withMessage(message: String): DownloadError =
        when (this) {
            is DownloadError.ContentUnavailable -> DownloadError.ContentUnavailable(message, this)
            is DownloadError.NoMedia -> DownloadError.NoMedia(message, this)
            is DownloadError.UnsupportedPlatform -> DownloadError.UnsupportedPlatform(message, this)
            is DownloadError.DownloadFailed -> DownloadError.DownloadFailed(message, this)
            is DownloadError.NotImplemented -> DownloadError.NotImplemented(message, this)
            is DownloadError.RateLimited -> DownloadError.RateLimited(message, this)
        }

    private companion object {
        val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)
    }
}
