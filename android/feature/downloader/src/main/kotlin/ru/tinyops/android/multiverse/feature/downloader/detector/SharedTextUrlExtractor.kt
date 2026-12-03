package ru.tinyops.android.multiverse.feature.downloader.detector

import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.PlatformDetector

/**
 * Extracts URLs from shared text such as "Video title https://youtu.be/...".
 */
object SharedTextUrlExtractor {
    private val urlPattern = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

    private val trailingPunctuation =
        charArrayOf(
            '.', ',', ';', ':', '!', '?', ')', ']', '}', '>', '"', '\'',
        )

    /** First URL in [text] regardless of platform, or null. */
    fun firstUrl(text: String): String? = candidates(text).firstOrNull()

    /** First URL in [text] that [detector] recognizes, or null. */
    fun firstSupportedUrl(
        text: String,
        detector: PlatformDetector,
    ): String? = candidates(text).firstOrNull { detector.detect(it) != Platform.UNKNOWN }

    /** Every URL in [text], in order, with trailing punctuation removed. */
    fun candidates(text: String): List<String> =
        urlPattern.findAll(text)
            .map { trimTrailingPunctuation(it.value) }
            .filter { it.isNotEmpty() }
            .toList()

    private fun trimTrailingPunctuation(url: String): String {
        var end = url.length
        while (end > 0 && url[end - 1] in trailingPunctuation) {
            end--
        }
        return url.substring(0, end)
    }
}
