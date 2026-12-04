package ru.tinyops.android.multiverse.core.database.cookies

import ru.tinyops.android.multiverse.core.domain.Platform
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.time.Instant

/** Cookie data is empty or does not look like a Netscape cookie file. */
class InvalidCookieDataException(message: String) : IllegalArgumentException(message)

/** The platform does not accept cookies. */
class UnsupportedCookiePlatformException(
    val platform: Platform,
) : IllegalArgumentException("unsupported cookie platform: ${platform.key}")

/** Minimal Netscape cookie file validation matching the bot importer. */
object NetscapeCookies {
    private const val HEADER = "# Netscape HTTP Cookie File"
    private const val FIELD_COUNT = 7
    private const val SCAN_LINES = 20
    private const val NAME_FIELD = 5
    private const val EXPIRY_FIELD = 4
    private const val HTTP_ONLY_PREFIX = "#HttpOnly_"

    /** Cookies that carry the session of a platform and decide whether its file is still usable. */
    private val sessionCookies: Map<Platform, Set<String>> =
        mapOf(
            Platform.YOUTUBE to
                setOf(
                    "SID",
                    "HSID",
                    "SSID",
                    "APISID",
                    "SAPISID",
                    "__Secure-1PSID",
                    "__Secure-3PSID",
                    "__Secure-1PAPISID",
                    "__Secure-3PAPISID",
                    "LOGIN_INFO",
                ),
            Platform.INSTAGRAM to setOf("sessionid"),
            Platform.THREADS to setOf("sessionid"),
            Platform.REDDIT to setOf("reddit_session", "token_v2"),
        )

    private data class Cookie(
        val name: String,
        val expiry: Long,
    )

    /** True when [data] is text and contains the Netscape header or a tab-separated cookie line. */
    fun looksLikeNetscape(data: ByteArray): Boolean {
        val text = decodeText(data) ?: return false
        if (text.contains(HEADER)) {
            return true
        }
        return text.lineSequence()
            .take(SCAN_LINES)
            .map { it.trim() }
            .any { line -> line.isNotEmpty() && !line.startsWith("#") && line.split('\t').size >= FIELD_COUNT }
    }

    /**
     * True when the file's session cookies have all expired.
     *
     * Session cookies of the platform decide the state; when the file has none, every cookie is
     * considered. Expiry 0 marks a browser-session cookie, which cannot be judged and stays valid.
     */
    fun isExpired(
        data: ByteArray,
        platform: Platform,
        now: Instant = Instant.now(),
    ): Boolean {
        val cookies = parse(data)
        if (cookies.isEmpty()) return false

        val sessionNames = sessionCookies[platform].orEmpty()
        val session = cookies.filter { it.name in sessionNames }
        val relevant = if (session.isEmpty()) cookies else session
        if (relevant.none { it.expiry > 0 }) return false
        if (relevant.any { it.expiry == 0L }) return false
        return relevant.all { it.expiry <= now.epochSecond }
    }

    private fun parse(data: ByteArray): List<Cookie> {
        val text = decodeText(data) ?: return emptyList()
        val cookies = mutableListOf<Cookie>()
        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEach
            if (line.startsWith("#") && !line.startsWith(HTTP_ONLY_PREFIX)) return@forEach
            val fields = line.split('\t')
            if (fields.size < FIELD_COUNT) return@forEach
            val expiry = fields[EXPIRY_FIELD].trim().toLongOrNull() ?: return@forEach
            cookies += Cookie(name = fields[NAME_FIELD].trim(), expiry = expiry)
        }
        return cookies
    }

    private fun decodeText(data: ByteArray): String? {
        if (data.isEmpty() || data.contains(0)) {
            return null
        }
        return runCatching {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(data))
                .toString()
        }.getOrNull()
    }
}
