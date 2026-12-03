package ru.tinyops.android.multiverse.core.domain

/** Maps a URL to the platform it belongs to. */
interface PlatformDetector {
    fun detect(url: String): Platform
}

/** Downloads all media items of a URL. */
interface Downloader {
    suspend fun download(url: String): MediaResult

    fun supports(platform: Platform): Boolean
}

/** Available target heights for video downloads. */
enum class Quality(val apiValue: String, val label: String) {
    P360("360p", "360p"),
    P480("480p", "480p"),
    P720("720p", "720p"),
    P1080("1080p", "1080p"),
    BEST("best", "Best"),
    ;

    companion object {
        val default: Quality = P720

        fun fromApiValue(value: String): Quality = entries.firstOrNull { it.apiValue == value } ?: default
    }
}

/** A single available resolution with its estimated size. */
data class FormatEntry(
    val height: Int,
    val size: Long = 0,
)

/** Size information extracted from format metadata. */
data class FormatSummary(
    val title: String = "",
    val durationSeconds: Double = 0.0,
    val minHeight: Int = 0,
    val minSize: Long = 0,
    val height720Size: Long = 0,
    val maxHeight: Int = 0,
    val maxSize: Long = 0,
    val entries: List<FormatEntry> = emptyList(),
)

/** Downloader that supports a specific quality, audio extraction, and format inspection. */
interface QualityDownloader {
    suspend fun downloadQuality(
        url: String,
        quality: Quality,
    ): MediaResult

    suspend fun downloadBest(url: String): MediaResult

    suspend fun downloadAudio(url: String): MediaResult

    suspend fun analyzeFormats(url: String): FormatSummary
}
