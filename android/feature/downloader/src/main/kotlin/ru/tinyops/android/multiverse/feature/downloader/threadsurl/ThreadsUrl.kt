package ru.tinyops.android.multiverse.feature.downloader.threadsurl

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import ru.tinyops.android.multiverse.core.domain.DownloadError
import java.math.BigInteger

/**
 * Pure Threads URL helpers. [ThreadsUrlCanonicalizer] adds redirect resolution.
 *
 * Threads shares posts as /share/CODE links that land either on a post URL or on
 * the root URL with the post carried as a numeric injected_media_ids value. The
 * numeric id is the base64url shortcode of the post, so both forms can be mapped
 * back to a /t/CODE short link.
 */
object ThreadsUrl {
    const val DEFAULT_USER_AGENT: String =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    const val MAX_REDIRECTS: Int = 10

    private const val CANONICAL_HOST = "https://www.threads.com"

    private const val SHORTCODE_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    private const val MEDIA_ID_CODE_LENGTH = 11

    private val threadsHosts = setOf("www.threads.com", "threads.com", "www.threads.net", "threads.net")

    /**
     * Rewrites a Threads post URL to its canonical form without network access.
     *
     * @throws DownloadError.UnsupportedPlatform when [rawUrl] is not a Threads post URL.
     * @throws DownloadError.ContentUnavailable when the URL is Meta's invalid post page.
     * @throws DownloadError.DownloadFailed when the URL is a /share/ link that needs
     * [ThreadsUrlCanonicalizer.resolve].
     */
    fun canonical(rawUrl: String): String {
        val url =
            parse(rawUrl)
                ?: throw DownloadError.UnsupportedPlatform("threads: unsupported URL: $rawUrl")
        val host = url.host.lowercase()
        if (host !in threadsHosts) {
            throw DownloadError.UnsupportedPlatform("threads: not a Threads host: $host")
        }
        return canonicalPath(url, url.encodedPath.trimEnd('/'), url.queryParameter("xmt"))
    }

    private fun canonicalPath(
        url: HttpUrl,
        path: String,
        xmt: String?,
    ): String {
        if (path.startsWith("/t/")) {
            return withXmt("$CANONICAL_HOST$path", xmt)
        }
        postShortUrl(path)?.let { return withXmt("$CANONICAL_HOST$it", xmt) }
        if (path.isEmpty()) {
            rootShortUrl(url, xmt)?.let { return it }
        }
        if (path.startsWith("/share/")) {
            throw DownloadError.DownloadFailed("threads: URL requires redirect resolution: $path")
        }
        throw DownloadError.UnsupportedPlatform("threads: unexpected path \"$path\"")
    }

    private fun postShortUrl(path: String): String? {
        val parts = path.split("/")
        return if (parts.size >= 4 && parts[2] == "post" && parts[1].startsWith("@")) {
            "/${parts[1]}/post/${parts[3]}"
        } else {
            null
        }
    }

    private fun rootShortUrl(
        url: HttpUrl,
        xmt: String?,
    ): String? {
        val mediaId = mediaIdFromParam(url.queryParameter("injected_media_ids"))
        val code = mediaId?.let { shortcodeFromMediaId(it) }
        if (code != null) {
            return withXmt("$CANONICAL_HOST/t/$code", xmt)
        }
        val reason = url.queryParameter("error")
        if (!reason.isNullOrEmpty()) {
            throw DownloadError.ContentUnavailable(
                "threads: post is deleted, private, or requires login: $reason",
            )
        }
        return null
    }

    /** True when [rawUrl] is a Threads /share/ link that has to be resolved over HTTP. */
    fun isShareLink(rawUrl: String): Boolean {
        val url = parse(rawUrl) ?: return false
        return url.host.lowercase() in threadsHosts && url.encodedPath.trimEnd('/').startsWith("/share/")
    }

    /** Extracts the post shortcode from a /t/CODE or /@user/post/CODE URL. */
    fun shortcode(rawUrl: String): String? {
        val canonical =
            try {
                canonical(rawUrl)
            } catch (ignored: DownloadError) {
                return null
            }
        val path = canonical.toHttpUrlOrNull()?.encodedPath?.trimEnd('/') ?: return null
        return path.substringAfterLast('/').ifEmpty { null }
    }

    /** Extracts the opaque token from a /share/CODE link. */
    fun shareCode(rawUrl: String): String? {
        val path = parse(rawUrl)?.encodedPath?.trimEnd('/') ?: return null
        if (!path.startsWith("/share/")) {
            return null
        }
        val code = path.removePrefix("/share/")
        if (code.isEmpty() || code.contains('/')) {
            return null
        }
        return code
    }

    /** Converts a numeric media id into the base64url shortcode used in post URLs. */
    fun shortcodeFromMediaId(mediaId: String): String? {
        val value = mediaId.trim().substringBefore('_')
        if (value.isEmpty()) {
            return null
        }
        val number = value.toBigIntegerOrNull() ?: return null
        if (number.signum() <= 0) {
            return null
        }

        val base = BigInteger.valueOf(SHORTCODE_ALPHABET.length.toLong())
        var current = number
        val code = StringBuilder()
        while (current.signum() > 0) {
            val (quotient, remainder) = current.divideAndRemainder(base)
            code.append(SHORTCODE_ALPHABET[remainder.toInt()])
            current = quotient
        }
        return code.reverse().toString()
    }

    /** Decodes the media id encoded by a post shortcode. */
    fun mediaIdFromShortcode(code: String): String? {
        val value = if (code.length > MEDIA_ID_CODE_LENGTH) code.substring(0, MEDIA_ID_CODE_LENGTH) else code
        if (value.isEmpty()) {
            return null
        }

        val base = BigInteger.valueOf(SHORTCODE_ALPHABET.length.toLong())
        var number = BigInteger.ZERO
        for (char in value) {
            val digit = SHORTCODE_ALPHABET.indexOf(char)
            if (digit < 0) {
                return null
            }
            number = number.multiply(base).add(BigInteger.valueOf(digit.toLong()))
        }
        if (number.signum() <= 0) {
            return null
        }
        return number.toString()
    }

    /** True when [value] looks like a positive numeric media id. */
    fun isMediaId(value: String): Boolean {
        val number = value.toBigIntegerOrNull() ?: return false
        return number.signum() > 0
    }

    /** First id of an injected_media_ids value, which is a JSON array of strings. */
    internal fun mediaIdFromParam(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) {
            return null
        }
        if (!value.startsWith("[")) {
            return value.takeIf { isMediaId(it) }
        }
        return firstJsonString(value)
    }

    private fun firstJsonString(value: String): String? {
        var index = 1
        while (index < value.length && value[index].isWhitespace()) {
            index++
        }
        if (index >= value.length || value[index] != '"') {
            return null
        }
        index++
        val end = value.indexOf('"', index)
        if (end < 0) {
            return null
        }
        return value.substring(index, end)
    }

    private fun withXmt(
        url: String,
        xmt: String?,
    ): String {
        if (xmt.isNullOrEmpty()) {
            return url
        }
        return url.toHttpUrl().newBuilder().addQueryParameter("xmt", xmt).build().toString()
    }

    private fun parse(rawUrl: String): HttpUrl? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return null
        }
        val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        return withScheme.toHttpUrlOrNull()
    }
}
