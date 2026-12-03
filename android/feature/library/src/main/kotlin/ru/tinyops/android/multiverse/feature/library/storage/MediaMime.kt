package ru.tinyops.android.multiverse.feature.library.storage

import android.webkit.MimeTypeMap
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.MediaType
import java.io.File

/** Resolves the MIME type of a library file with a sensible fallback per media kind. */
internal object MediaMime {
    fun typeFor(media: DownloadedMedia): String {
        media.mimeType?.takeIf { it.isNotBlank() }?.let { return it }
        val extension = File(media.filePath).extension.lowercase()
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)?.let { return it }
        return when (media.mediaType) {
            MediaType.VIDEO -> "video/mp4"
            MediaType.AUDIO -> "audio/mp4"
            MediaType.ANIMATION -> "image/gif"
            MediaType.PHOTO -> "image/jpeg"
        }
    }
}
