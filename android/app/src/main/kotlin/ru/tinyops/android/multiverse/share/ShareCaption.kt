package ru.tinyops.android.multiverse.share

import ru.tinyops.android.multiverse.core.domain.DownloadedMedia

/** Per-share switches that adjust the caption and the subject of a shared download. */
data class ShareCaptionOptions(
    val removeTitle: Boolean = false,
    val removeEmojis: Boolean = false,
)

/**
 * Caption of a download shared from the share sheet: the title, the post text, and the source
 * link, without repetitions. Items of one download carry the same caption, so the first is enough.
 *
 * With [ShareCaptionOptions.removeTitle] only the source link is kept. With
 * [ShareCaptionOptions.removeEmojis] emojis are stripped from the title and the post text; the
 * source link is never altered.
 */
fun shareCaption(
    items: List<DownloadedMedia>,
    options: ShareCaptionOptions = ShareCaptionOptions(),
): String? {
    val media = items.firstOrNull() ?: return null
    if (options.removeTitle) {
        return media.sourceUrl.trim().ifEmpty { null }
    }
    val parts =
        listOf(media.title, media.description)
            .map { text -> if (options.removeEmojis) stripEmojis(text) else text }
            .map { it.trim() } + media.sourceUrl.trim()
    return parts
        .filter { it.isNotEmpty() }
        .distinct()
        .joinToString("\n\n")
        .ifEmpty { null }
}

/**
 * Subject of a download shared from the share sheet: the trimmed title of the first item, or
 * `null` when it is blank or [ShareCaptionOptions.removeTitle] is set.
 */
fun shareSubject(
    items: List<DownloadedMedia>,
    options: ShareCaptionOptions = ShareCaptionOptions(),
): String? {
    if (options.removeTitle) {
        return null
    }
    val title = items.firstOrNull()?.title ?: return null
    val text = if (options.removeEmojis) stripEmojis(title) else title
    return text.trim().ifEmpty { null }
}
