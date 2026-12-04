package ru.tinyops.android.multiverse.feature.downloader.ui

import ru.tinyops.android.multiverse.feature.downloader.detector.SharedTextUrlExtractor

/** Normalization and filtering of text typed into the link field. */
object UrlInput {
    private const val ALLOWED_CHARACTERS =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~:/?#[]@!$&'()*+,;=%"

    private val scheme = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")
    private val whitespace = Regex("\\s+")

    /**
     * Keeps only URL characters and extracts the link part from pasted text.
     */
    fun sanitizeInput(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val looksPasted = trimmed.any { it.isWhitespace() } || hasEmbeddedScheme(trimmed)
        if (looksPasted) {
            extract(trimmed)?.let { return filter(it) }
        }
        return filter(trimmed)
    }

    /** First link-like value in [text], with or without a scheme. */
    fun extract(text: String): String? {
        SharedTextUrlExtractor.firstUrl(text)?.let { return it }
        return text.split(whitespace).firstOrNull { looksLikeUrl(it) }
    }

    /** Adds the https scheme when the link does not have one. */
    fun normalize(raw: String): String {
        val filtered = filter(raw)
        if (filtered.isEmpty()) return ""
        return if (scheme.containsMatchIn(filtered)) filtered else "https://$filtered"
    }

    /** True when [value] has a host with a dot, so it can be a real link. */
    fun looksLikeUrl(value: String): Boolean {
        val normalized = normalize(value)
        if (!scheme.containsMatchIn(normalized)) return false
        val authority =
            normalized
                .substringAfter("://")
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
                .substringBefore(':')
        return authority.contains('.') && authority.split('.').all { it.isNotEmpty() }
    }

    private fun hasEmbeddedScheme(value: String): Boolean =
        value.indexOf("http://", ignoreCase = true) > 0 ||
            value.indexOf("https://", ignoreCase = true) > 0

    private fun filter(value: String): String =
        buildString(value.length) {
            value.forEach { character ->
                if (character in ALLOWED_CHARACTERS) append(character)
            }
        }
}
