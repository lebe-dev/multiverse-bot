package ru.tinyops.android.multiverse.feature.downloader.probe

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
     * Writes a JPEG preview as thumb.jpg into [directory].
     *
     * Videos use the first frame from [MediaMetadataRetriever]; photos and animations are
     * decoded with [BitmapFactory]. No bundled native extractor is involved.
     * Returns null for audio files and unreadable media.
     */
    suspend fun writeThumbnail(
        filePath: String,
        directory: File,
    ): File? =
        withContext(Dispatchers.IO) {
            val file = File(filePath)
            if (!file.isFile) return@withContext null

            val frame = videoFrame(filePath) ?: imageBitmap(filePath) ?: return@withContext null
            try {
                directory.mkdirs()
                val target = File(directory, THUMBNAIL_NAME)
                val scaled = scaledForThumbnail(frame)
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
                }
            } finally {
                frame.recycle()
            }
        }

    private fun videoFrame(filePath: String): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(filePath)
            if (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != "yes") {
                null
            } else {
                retriever.getFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0)
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun imageBitmap(filePath: String): Bitmap? {
        val bounds =
            BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
        BitmapFactory.decodeFile(filePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val options =
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        return BitmapFactory.decodeFile(filePath, options)
    }

    private fun sampleSize(
        width: Int,
        height: Int,
    ): Int {
        var sample = 1
        while (width / sample > DECODE_MAX_SIZE || height / sample > DECODE_MAX_SIZE) {
            sample *= 2
        }
        return sample
    }

    private fun scaledForThumbnail(frame: Bitmap): Bitmap =
        if (frame.width > THUMBNAIL_WIDTH) {
            val height =
                (frame.height * (THUMBNAIL_WIDTH.toFloat() / frame.width))
                    .roundToInt()
                    .coerceAtLeast(1)
            frame.scale(THUMBNAIL_WIDTH, height, filter = true)
        } else {
            frame
        }

    private fun MediaMetadataRetriever.intMetadata(key: Int): Int = extractMetadata(key)?.toIntOrNull() ?: 0

    private fun MediaMetadataRetriever.longMetadata(key: Int): Long = extractMetadata(key)?.toLongOrNull() ?: 0L

    private companion object {
        const val THUMBNAIL_NAME = "thumb.jpg"
        const val THUMBNAIL_WIDTH = 512
        const val THUMBNAIL_QUALITY = 85
        const val DECODE_MAX_SIZE = 1024
    }
}
