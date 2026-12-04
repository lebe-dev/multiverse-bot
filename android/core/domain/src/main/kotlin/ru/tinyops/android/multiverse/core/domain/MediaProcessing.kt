package ru.tinyops.android.multiverse.core.domain

/** Technical metadata of a downloaded media file. */
data class MediaMetadata(
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0,
    val mimeType: String? = null,
    val sizeBytes: Long = 0,
)

/** Reads technical metadata from a local media file. */
interface MediaProber {
    suspend fun probe(filePath: String): MediaMetadata
}

/**
 * Muxing and audio extraction backed by a bundled ffmpeg implementation.
 * Implementations run work in a scratch directory and return the produced file path.
 */
interface MediaProcessor {
    /** Merges separate video and audio tracks into a single container. */
    suspend fun mux(
        videoPath: String,
        audioPath: String,
        outputPath: String,
    ): String

    /** Extracts the audio track into a standalone audio file. */
    suspend fun extractAudio(
        inputPath: String,
        outputPath: String,
    ): String

    /** Copies the video stream into a silent file without re-encoding it. */
    suspend fun removeAudio(
        inputPath: String,
        outputPath: String,
    ): String

    /** Downloads an HLS playlist into a single local file. */
    suspend fun downloadHls(
        url: String,
        outputPath: String,
        headers: Map<String, String> = emptyMap(),
    ): String
}
