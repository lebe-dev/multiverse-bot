package ru.tinyops.android.multiverse.feature.downloader.threadsandroid

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.Platform
import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.util.Base64

/** Session values copied from the Threads Netscape cookie file. */
internal data class ThreadsSession(
    val userId: String,
    val mid: String?,
    val authorization: String,
)

/**
 * Builds a Threads session from materialized cookies.
 *
 * The file is read again for every API request so that freshly imported cookies
 * apply without recreating the downloader.
 */
internal class ThreadsSessionLoader(
    private val materializer: CookieMaterializer,
) {
    suspend fun load(): ThreadsSession {
        val file = materializer.materialize(Platform.THREADS) ?: failSession()
        val values = readValues(file)
        val sessionId = decodeSessionId(values["sessionid"])
        val userId = values["ds_user_id"]?.takeIf { it.isNotEmpty() } ?: sessionId.substringBefore(':')
        val payload =
            buildJsonObject {
                put("ds_user_id", userId)
                put("sessionid", sessionId)
            }.toString()
        val authorization = "Bearer IGT:2:" + Base64.getEncoder().encodeToString(payload.toByteArray())
        return ThreadsSession(userId, values["mid"], authorization)
    }

    private fun readValues(file: File): Map<String, String> {
        val values = mutableMapOf<String, String>()
        try {
            file.useLines { lines ->
                for (line in lines) {
                    val trimmed = line.trim().removePrefix("#HttpOnly_")
                    if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                        val fields = trimmed.split('\t')
                        if (fields.size >= 7 && isSessionDomain(fields[0])) {
                            values[fields[5]] = fields[6]
                        }
                    }
                }
            }
        } catch (error: IOException) {
            failSession(error.message, error)
        }
        return values
    }

    private fun decodeSessionId(raw: String?): String {
        if (raw.isNullOrEmpty()) {
            failSession("sessionid cookie is missing")
        }
        val decoded =
            try {
                URLDecoder.decode(raw.replace("+", "%2B"), Charsets.UTF_8.name())
            } catch (error: IllegalArgumentException) {
                failSession("sessionid cookie is not URL-encoded: ${error.message}", error)
            }
        if (decoded.isEmpty()) {
            failSession("sessionid cookie is empty")
        }
        return decoded
    }

    private fun isSessionDomain(domain: String): Boolean {
        val normalized = domain.trimStart('.').lowercase()
        return SESSION_DOMAINS.any { normalized == it || normalized.endsWith(".$it") }
    }

    private fun failSession(
        detail: String? = null,
        cause: Throwable? = null,
    ): Nothing = throw noSession(detail, cause)

    private fun noSession(
        detail: String? = null,
        cause: Throwable? = null,
    ): DownloadError.NotImplemented =
        DownloadError.NotImplemented(if (detail == null) NO_SESSION else "$NO_SESSION: $detail", cause)

    private companion object {
        const val NO_SESSION = "threads android: no session cookies, upload them first"
        val SESSION_DOMAINS = listOf("threads.com", "threads.net", "instagram.com")
    }
}
