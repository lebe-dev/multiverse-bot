package ru.tinyops.android.multiverse.core.database.cookies

import ru.tinyops.android.multiverse.core.domain.Platform
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.time.Instant

/** An import has invalid Netscape data or no usable cookies for the selected platform. */
class InvalidCookieDataException(message: String) : IllegalArgumentException(message)

/** The platform does not accept cookies. */
class UnsupportedCookiePlatformException(
    val platform: Platform,
) : IllegalArgumentException("unsupported cookie platform: ${platform.key}")

/** Validates Netscape cookie imports and checks the expiry of stored cookies. */
object NetscapeCookies {
    private const val HEADER = "# Netscape HTTP Cookie File"
    private const val FIELD_COUNT = 7
    private const val HTTP_ONLY_PREFIX = "#HttpOnly_"
    private val expiryPattern = Regex("[0-9]+(?:\\.[0-9]+)?")
    private val hostPattern = Regex("[a-z0-9-]+(?:\\.[a-z0-9-]+)*")
    private val namePattern = Regex("[!#$%&'*+.^_\\x60|~0-9A-Za-z-]*")
    private val platformHosts =
        mapOf(
            Platform.YOUTUBE to setOf("youtube.com"),
            Platform.INSTAGRAM to setOf("instagram.com"),
            Platform.THREADS to setOf("threads.com", "threads.net", "instagram.com"),
            Platform.REDDIT to setOf("reddit.com"),
        )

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
        val host: String,
        val name: String,
        val hasValue: Boolean,
        val expiry: Double,
    ) {
        fun isCurrent(now: Instant): Boolean = expiry == 0.0 || expiry > now.epochSecond
    }

    fun prepareImport(
        data: ByteArray,
        platform: Platform,
        now: Instant = Instant.now(),
    ): ByteArray {
        val text = decodeText(data).orEmpty()
        val cookies =
            cookieLines(text).map { line ->
                parse(line) ?: throw InvalidCookieDataException("invalid Netscape cookie row")
            }.toList()
        if (cookies.none { it.isUsableFor(platform) && it.isCurrent(now) }) {
            throw InvalidCookieDataException("no usable cookies for ${platform.key}")
        }
        return if (text.startsWith(HEADER) || text.startsWith("# HTTP Cookie File")) {
            text.toByteArray()
        } else {
            "$HEADER\n$text".toByteArray()
        }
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
        val text = decodeText(data) ?: return false
        val cookies = cookieLines(text).mapNotNull(::parse).filter { it.isUsableFor(platform) }.toList()

        val sessionNames = sessionCookies[platform].orEmpty()
        val session = cookies.filter { it.name in sessionNames }
        val relevant = if (session.isEmpty()) cookies else session
        return relevant.isNotEmpty() && relevant.none { it.isCurrent(now) }
    }

    private fun Cookie.isUsableFor(platform: Platform): Boolean =
        name.isNotEmpty() && hasValue && platformHosts[platform].orEmpty().any { host == it || host.endsWith(".$it") }

    private fun cookieLines(text: String): Sequence<String> =
        text.lineSequence()
            .filter { it.isNotBlank() && (!it.startsWith("#") || it.startsWith(HTTP_ONLY_PREFIX)) }
            .map { it.removePrefix(HTTP_ONLY_PREFIX) }

    private fun parse(line: String): Cookie? {
        val fields = line.split('\t')
        if (fields.size != FIELD_COUNT || line.any { it.isISOControl() && it != '\t' }) return null

        val (domain, includeSubdomains, path) = fields
        val secure = fields[3]
        val expires = fields[4]
        val host = domain.removePrefix(".").lowercase()
        if (!hostPattern.matches(host) || !path.startsWith("/") || !namePattern.matches(fields[5])) return null
        if (includeSubdomains != (if (domain.startsWith(".")) "TRUE" else "FALSE")) return null
        if (secure != "TRUE" && secure != "FALSE") return null
        val expiry =
            when {
                expires.isEmpty() -> 0.0
                expiryPattern.matches(expires) -> expires.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
                else -> return null
            }
        return Cookie(host, fields[5], fields[6].isNotBlank(), expiry)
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
        }.getOrNull()?.removePrefix("\uFEFF")?.trimStart('\r', '\n')
    }
}
