package ru.tinyops.android.multiverse.feature.downloader.giphy

import java.net.URI

/** Extracts the opaque GIPHY asset id from page, embed, and CDN URLs. */
internal object GiphyUrl {
    private val idPattern = Regex("^[A-Za-z0-9]+$")

    fun extractId(rawUrl: String): String? {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (host != "giphy.com" && !host.endsWith(".giphy.com")) {
            return null
        }
        val parts = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) {
            return null
        }

        val candidate =
            when {
                parts[0] == "media" -> {
                    var rest = parts.drop(1)
                    if (rest.isNotEmpty() && rest[0].startsWith("v1.")) {
                        rest = rest.drop(1)
                    }
                    rest.firstOrNull().orEmpty()
                }
                host == "i.giphy.com" && parts.size == 1 -> parts[0].substringBeforeLast('.')
                (parts[0] == "gifs" || parts[0] == "stickers" || parts[0] == "embed") && parts.size >= 2 ->
                    parts[1].substringAfterLast('-')
                else -> ""
            }

        return candidate.takeIf { idPattern.matches(it) }
    }
}
