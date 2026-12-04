package ru.tinyops.android.multiverse.feature.watchers.instagram

import java.io.File

/** Reads Netscape cookie files materialized by the cookie manager. */
internal object NetscapeCookieReader {
    fun read(
        file: File,
        domainSuffix: String,
    ): Map<String, String> {
        val cleanSuffix = domainSuffix.trimStart('.').lowercase()
        val cookies = linkedMapOf<String, String>()
        file.useLines { lines ->
            lines.forEach { rawLine ->
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty()) return@forEach
                val normalized =
                    if (trimmed.startsWith(HTTP_ONLY_PREFIX, ignoreCase = true)) {
                        trimmed.substring(HTTP_ONLY_PREFIX.length)
                    } else if (trimmed.startsWith('#')) {
                        return@forEach
                    } else {
                        trimmed
                    }
                val fields = normalized.split('\t')
                if (fields.size < 7) return@forEach
                val domain = fields[0].trimStart('.').lowercase()
                if (domain != cleanSuffix && !domain.endsWith(".$cleanSuffix")) return@forEach
                val name = fields[5]
                val value = fields[6]
                if (name.isNotEmpty()) cookies[name] = value
            }
        }
        return cookies
    }

    private const val HTTP_ONLY_PREFIX = "#HttpOnly_"

    fun header(cookies: Map<String, String>): String =
        cookies.entries.joinToString("; ") { (name, value) -> "$name=$value" }
}
