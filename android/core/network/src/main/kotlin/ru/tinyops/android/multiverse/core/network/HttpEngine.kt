package ru.tinyops.android.multiverse.core.network

import java.io.File
import java.net.URLEncoder

/** Request body of a write request. */
sealed interface HttpRequestBody {
    val contentType: String

    data class Text(
        val text: String,
        override val contentType: String = "text/plain; charset=utf-8",
    ) : HttpRequestBody

    data class Bytes(
        val bytes: ByteArray,
        override val contentType: String = "application/octet-stream",
    ) : HttpRequestBody

    /** URL-encoded form sent as application/x-www-form-urlencoded. */
    data class Form(
        val fields: Map<String, String>,
    ) : HttpRequestBody {
        val encoded: String
            get() =
                fields.entries.joinToString("&") { (name, value) ->
                    "${encode(name)}=${encode(value)}"
                }

        override val contentType: String
            get() = "application/x-www-form-urlencoded; charset=UTF-8"
    }
}

private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())

/** A single HTTP request handled by an [HttpEngine]. */
data class HttpRequest(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val body: HttpRequestBody? = null,
    val followRedirects: Boolean = true,
)

/** Response with the body buffered in memory. */
class HttpResponse(
    val statusCode: Int,
    val body: ByteArray,
    val finalUrl: String,
    val headers: Map<String, String> = emptyMap(),
) {
    val isSuccessful: Boolean
        get() = statusCode in 200..299

    fun header(name: String): String? = headers.entries.firstOrNull { it.key.equals(name, true) }?.value

    fun bodyText(): String = body.toString(Charsets.UTF_8)
}

/** Executes HTTP requests over OkHttp or Cronet. */
interface HttpEngine {
    /** User-Agent sent when a request does not carry its own. */
    val userAgent: String

    suspend fun execute(request: HttpRequest): HttpResponse

    /** Streams the response body into [target] and returns the number of bytes written. */
    suspend fun download(
        request: HttpRequest,
        target: File,
    ): Long
}
