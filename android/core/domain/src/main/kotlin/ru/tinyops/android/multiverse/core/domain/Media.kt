package ru.tinyops.android.multiverse.core.domain

/**
 * Kind of a downloaded media file.
 */
enum class MediaType {
    VIDEO,
    PHOTO,
    ANIMATION,
    AUDIO,
}

/**
 * A single downloaded media file belonging to a post or album.
 */
data class MediaItem(
    val type: MediaType,
    val filePath: String,
    val size: Long = 0,
    val url: String = "",
    val mimeType: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0,
    /** Subtitle files downloaded next to the media file. */
    val subtitlePaths: List<String> = emptyList(),
)

/**
 * Result of downloading a URL that may contain one or more media items.
 */
data class MediaResult(
    val items: List<MediaItem> = emptyList(),
    val title: String = "",
    /** Caption or description of the source post, kept with the downloaded media. */
    val description: String = "",
    val platform: Platform = Platform.UNKNOWN,
    val url: String = "",
) {
    /** Size of the largest single item in bytes. */
    val maxItemSize: Long
        get() = items.maxOfOrNull { it.size } ?: 0L

    /** Sum of all item sizes in bytes. */
    val totalSize: Long
        get() = items.sumOf { it.size }

    /** True when at least one item is a video or a looping animation. */
    val hasVideo: Boolean
        get() = items.any { it.type == MediaType.VIDEO || it.type == MediaType.ANIMATION }

    /** True when at least one item is a still image. */
    val hasPhotos: Boolean
        get() = items.any { it.type == MediaType.PHOTO }

    val isEmpty: Boolean
        get() = items.isEmpty()

    /** First item, or null for an empty result. */
    fun firstItem(): MediaItem? = items.firstOrNull()
}
