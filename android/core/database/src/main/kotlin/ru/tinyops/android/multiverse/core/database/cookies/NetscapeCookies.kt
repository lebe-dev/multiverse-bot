package ru.tinyops.android.multiverse.core.database.cookies

import ru.tinyops.android.multiverse.core.domain.Platform
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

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
