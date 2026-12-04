package ru.tinyops.android.multiverse.share

import ru.tinyops.android.multiverse.core.domain.DownloadedMedia

/**
 * Caption of a download shared from the share sheet: the title, the post text, and the source
 * link, without repetitions. Items of one download carry the same caption, so the first is enough.
 */
fun shareCaption(items: List<DownloadedMedia>): String? {
    val media = items.firstOrNull() ?: return null
    return listOf(media.title, media.description, media.sourceUrl)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .joinToString("\n\n")
        .ifEmpty { null }
}
