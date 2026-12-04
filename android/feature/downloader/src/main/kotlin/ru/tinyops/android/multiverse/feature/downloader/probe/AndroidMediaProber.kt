package ru.tinyops.android.multiverse.feature.downloader.probe

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.tinyops.android.multiverse.core.domain.MediaMetadata
import ru.tinyops.android.multiverse.core.domain.MediaProber
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/** Reads technical metadata and preview frames with [MediaMetadataRetriever]. */
class AndroidMediaProber : MediaProber {
    override suspend fun probe(filePath: String): MediaMetadata =
        withContext(Dispatchers.IO) {
            val file = File(filePath)
            if (!file.isFile) return@withContext MediaMetadata()

            val retriever = MediaMetadataRetriever()
            try {
                runCatching {
                    retriever.setDataSource(filePath)
                    val width = retriever.intMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    val height = retriever.intMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    val rotation = retriever.intMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    val rotated = rotation == 90 || rotation == 270
                    MediaMetadata(
                        width = if (rotated) height else width,
                        height = if (rotated) width else height,
                        durationMs = retriever.longMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION),
                        mimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE),
                        sizeBytes = file.length(),
                    )
                }.getOrElse { MediaMetadata(sizeBytes = file.length()) }
            } finally {
                runCatching { retriever.release() }
            }
        }

    /**
     * Writes a JPEG preview of the first video frame as thumb.jpg into [directory].
     *
     * Returns the written file, or null for audio files and unreadable videos.
     */
    suspend fun writeThumbnail(
        videoPath: String,
        directory: File,
    ): File? =
        withContext(Dispatchers.IO) {
            val file = File(videoPath)
            if (!file.isFile) return@withContext null

            val retriever = MediaMetadataRetriever()
            try {
                val frame =
                    runCatching {
                        retriever.setDataSource(videoPath)
                        if (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != "yes") {
                            return@runCatching null
                        }
                        retriever.getFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            ?: retriever.getFrameAtTime(0)
                    }.getOrNull() ?: return@withContext null

                directory.mkdirs()
                val target = File(directory, THUMBNAIL_NAME)
                val scaled =
                    if (frame.width > THUMBNAIL_WIDTH) {
                        val height =
                            (frame.height * (THUMBNAIL_WIDTH.toFloat() / frame.width))
                                .roundToInt()
                                .coerceAtLeast(1)
                        frame.scale(THUMBNAIL_WIDTH, height, filter = true)
                    } else {
                        frame
                    }
                try {
                    val written =
                        runCatching {
                            FileOutputStream(target).use {
                                scaled.compress(Bitmap.CompressFormat.JPEG, THUMBNAIL_QUALITY, it)
                            }
                        }.getOrDefault(false)
                    if (written) {
                        target
                    } else {
                        target.delete()
                        null
                    }
                } finally {
                    if (scaled !== frame) scaled.recycle()
                    frame.recycle()
                }
            } finally {
                runCatching { retriever.release() }
            }
        }

    private fun MediaMetadataRetriever.intMetadata(key: Int): Int = extractMetadata(key)?.toIntOrNull() ?: 0

    private fun MediaMetadataRetriever.longMetadata(key: Int): Long = extractMetadata(key)?.toLongOrNull() ?: 0L

    private companion object {
        const val THUMBNAIL_NAME = "thumb.jpg"
        const val THUMBNAIL_WIDTH = 512
        const val THUMBNAIL_QUALITY = 85
    }
}
