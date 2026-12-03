package ru.tinyops.android.multiverse.feature.downloader.reddit

/** HTML entity decoding for Reddit JSON fields and manifest references. */
internal object RedditHtml {
    private val entity = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);")

    private val named =
        mapOf(
            "amp" to "&",
            "lt" to "<",
            "gt" to ">",
            "quot" to "\"",
            "apos" to "'",
        )

    fun unescape(value: String): String {
        if ('&' !in value) {
            return value
        }
        return entity.replace(value) { match ->
            val body = match.groupValues[1]
            when {
                body.startsWith("#x") -> codePoint(body.drop(2).toIntOrNull(16)) ?: match.value
                body.startsWith("#") -> codePoint(body.drop(1).toIntOrNull()) ?: match.value
                else -> named[body.lowercase()] ?: match.value
            }
        }
    }

    private fun codePoint(value: Int?): String? {
        if (value == null || value !in 0..MAX_CODE_POINT) {
            return null
        }
        return String(Character.toChars(value))
    }

    private const val MAX_CODE_POINT = 0x10FFFF
}
