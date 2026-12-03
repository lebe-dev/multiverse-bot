package ru.tinyops.android.multiverse.feature.watchers.instagram

import java.io.File

/** Reads Netscape cookie files materialized by the cookie manager. */
internal object NetscapeCookieReader {
    fun read(
        file: File,
        domainSuffix: String,
    ): Map<String, String> {
        val cookies = linkedMapOf<String, String>()
        file.useLines { lines ->
            lines.forEach { line ->
                val fields = line.trim().split('\t')
                if (fields.size < 7) return@forEach
                if (fields[0].startsWith('#')) return@forEach
                if (!fields[0].contains(domainSuffix, ignoreCase = true)) return@forEach
                val name = fields[5]
                val value = fields[6]
                if (name.isNotEmpty()) cookies[name] = value
            }
        }
        return cookies
    }

    fun header(cookies: Map<String, String>): String =
        cookies.entries.joinToString("; ") { (name, value) -> "$name=$value" }
}
