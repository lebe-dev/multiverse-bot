package ru.tinyops.android.multiverse.feature.watchers.instagram

import ru.tinyops.android.multiverse.core.domain.MediaType
import java.io.File

/** Helpers for the files yt-dlp writes when a single story is downloaded. */
internal object InstagramMediaFiles {
    /** The file named after [storyId], or the first file when the id is not part of the name. */
    fun findFileById(
        files: List<File>,
        storyId: String,
    ): File? =
        files.firstOrNull { it.name.startsWith("$storyId.") }
            ?: files.firstOrNull()

    fun detectMediaType(fileName: String): MediaType =
        when (fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase()) {
            "mp4", "mkv", "webm", "mov" -> MediaType.VIDEO
            else -> MediaType.PHOTO
        }
}
