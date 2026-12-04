package ru.tinyops.android.multiverse.feature.library

import androidx.media3.common.MimeTypes
import java.io.File
import java.util.Locale

/** A subtitle sidecar that sits next to a downloaded video. */
data class MediaSubtitle(
    val file: File,
    val language: String?,
    val label: String,
    val mimeType: String,
)

/**
 * Finds subtitle files stored with [videoPath].
 *
 * yt-dlp names them `<id>.<language>.<ext>`, so the language is read from the file name.
 */
fun subtitlesFor(videoPath: String): List<MediaSubtitle> {
    val video = File(videoPath)
    val directory = video.parentFile ?: return emptyList()
    return directory
        .listFiles()
        .orEmpty()
        .filter { it.isFile && it.length() > 0 && it.extension.lowercase() in SUBTITLE_EXTENSIONS }
        .mapNotNull { file ->
            val mimeType = SUBTITLE_MIME_TYPES[file.extension.lowercase()] ?: return@mapNotNull null
            val language = subtitleLanguage(file)
            MediaSubtitle(
                file = file,
                language = language,
                label = subtitleLabel(language),
                mimeType = mimeType,
            )
        }
        .sortedBy { it.label.lowercase(Locale.getDefault()) }
}

private fun subtitleLanguage(file: File): String? =
    file.nameWithoutExtension
        .substringAfterLast('.', "")
        .takeIf { LANGUAGE_TAG.matches(it) }

private fun subtitleLabel(language: String?): String {
    if (language == null) return "Subtitles"
    val automatic = language.contains("orig", ignoreCase = true)
    val base = language.substringBefore('-')
    val name =
        runCatching { Locale.forLanguageTag(base).getDisplayLanguage(Locale.getDefault()) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() && !it.equals("und", ignoreCase = true) }
            ?: language
    return if (automatic) "$name (auto)" else name
}

private val SUBTITLE_EXTENSIONS = setOf("vtt", "srt", "ass", "ssa")

private val SUBTITLE_MIME_TYPES =
    mapOf(
        "vtt" to MimeTypes.TEXT_VTT,
        "srt" to MimeTypes.APPLICATION_SUBRIP,
        "ass" to MimeTypes.TEXT_SSA,
        "ssa" to MimeTypes.TEXT_SSA,
    )

private val LANGUAGE_TAG = Regex("[A-Za-z]{2,3}(?:-[A-Za-z0-9]+)?")
