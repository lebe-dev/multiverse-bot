package ru.tinyops.android.multiverse.feature.downloader.lovethreads

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import ru.tinyops.android.multiverse.core.domain.DownloadError

/**
 * Parses the lovethreads.net API answer.
 *
 * The service reports failures with status "ok", an empty data field, and a
 * human-readable HTML message, so the message is surfaced as the error text.
 */
internal object LoveThreadsResponse {
    private val tagRegex = Regex("<[^>]*>")
    private val titleFirstLink = Regex("<a[^>]*title=\"Download Video\"[^>]*href=\"([^\"]+)\"")
    private val hrefFirstLink = Regex("<a[^>]*href=\"([^\"]+)\"[^>]*title=\"Download Video\"")

    fun parse(body: String): List<String> {
        val root =
            try {
                Json.parseToJsonElement(body) as JsonObject
            } catch (error: Exception) {
                fail(
                    "parse lovethreads.net response: ${error.message} (body starts with " +
                        "\"${body.take(200)}\")",
                    error,
                )
            }

        val status = root.string("status")
        val message = stripTags(root.string("mess"))
        if (status != "ok") {
            fail("lovethreads.net status $status: $message")
        }

        val data = root.string("data")
        if (data.isBlank()) {
            if (message.isEmpty()) {
                fail("lovethreads.net returned an empty response")
            }
            if (message.contains("private", ignoreCase = true)) {
                throw DownloadError.ContentUnavailable("lovethreads.net: $message")
            }
            fail("lovethreads.net: $message")
        }

        val urls = parseVideoUrls(data)
        if (urls.isNotEmpty()) {
            return urls
        }
        if (hasImages(data)) {
            throw DownloadError.NoMedia("post contains only images")
        }
        fail(
            "no video links in lovethreads.net response (markup may have changed): \"${data.take(200)}\"",
        )
    }

    /** Extracts video download URLs from the response HTML, keeping their order. */
    fun parseVideoUrls(html: String): List<String> {
        val seen = mutableSetOf<String>()
        val urls = mutableListOf<String>()
        for (regex in listOf(titleFirstLink, hrefFirstLink)) {
            for (match in regex.findAll(html)) {
                val url = match.groupValues[1].replace("&amp;", "&")
                if (seen.add(url)) {
                    urls += url
                }
            }
        }
        return urls
    }

    private fun stripTags(value: String): String =
        tagRegex.replace(value, "").split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

    private fun hasImages(html: String): Boolean = html.contains("icon-dlimage") || html.contains("photo-option")

    private fun fail(
        message: String,
        cause: Throwable? = null,
    ): Nothing = throw DownloadError.DownloadFailed(message, cause)
}

private fun JsonObject.string(name: String): String = (this[name] as? JsonPrimitive)?.contentOrNull.orEmpty()
