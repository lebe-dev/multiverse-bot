package ru.tinyops.android.multiverse.feature.downloader.ytdlp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import ru.tinyops.android.multiverse.core.domain.DownloadError
import ru.tinyops.android.multiverse.core.domain.FormatEntry
import ru.tinyops.android.multiverse.core.domain.FormatSummary

/** Format data needed from a single `formats` entry of `yt-dlp --dump-json`. */
internal data class YtDlpFormatInfo(
    val height: Int? = null,
    val vcodec: String? = null,
    val acodec: String? = null,
    val fileSize: Long? = null,
    val fileSizeApprox: Long? = null,
    val tbr: Double? = null,
)

/**
 * Parses the output of `yt-dlp --dump-json` into a compact summary.
 *
 * Only the first JSON object is read, which is the video itself because playlists are disabled.
 */
internal fun parseFormatsJson(raw: String): FormatSummary {
    val root = parseMetadataObject(raw)

    val formats =
        runCatching {
            root["formats"]?.jsonArray.orEmpty().mapNotNull { element ->
                (element as? JsonObject)?.let(::toFormatInfo)
            }
        }.getOrDefault(emptyList())

    return buildSummary(
        title = root.optString("title").orEmpty(),
        duration = root.optDouble("duration") ?: 0.0,
        formats = formats,
    )
}

/** Extracts the JSON object from output that may contain warnings or progress lines. */
private fun parseMetadataObject(raw: String): JsonObject {
    val from = raw.indexOf('{')
    val to = raw.lastIndexOf('}')
    if (from < 0 || to <= from) {
        throw DownloadError.DownloadFailed("yt-dlp returned no format metadata")
    }

    return runCatching { Json.parseToJsonElement(raw.substring(from, to + 1)).jsonObject }
        .getOrElse { throw DownloadError.DownloadFailed("invalid yt-dlp format metadata", it) }
}

/** Aggregates format sizes into the summary shown by the format picker. */
internal fun buildSummary(
    title: String,
    duration: Double,
    formats: List<YtDlpFormatInfo>,
): FormatSummary {
    val audioSize =
        formats
            .filter { it.vcodec.equals("none", ignoreCase = true) }
            .maxOfOrNull { it.estimatedSize(duration) }
            ?: 0L

    val sizesByHeight = linkedMapOf<Int, Long>()
    var minHeight = 0
    var minSize = 0L
    var height720Size = 0L
    var maxHeight = 0
    var maxSize = 0L

    for (format in formats) {
        val height = format.height ?: 0
        if (height == 0 || format.vcodec.equals("none", ignoreCase = true)) continue

        var size = format.estimatedSize(duration)
        if (format.acodec.equals("none", ignoreCase = true) && audioSize > 0) {
            size += audioSize
        }

        val knownSize = sizesByHeight[height]
        if (knownSize == null || size > knownSize) {
            sizesByHeight[height] = size
        }

        val belowMinHeight = height < minHeight || (height == minHeight && size < minSize)
        if (height >= MIN_VIDEO_HEIGHT && (minHeight == 0 || belowMinHeight)) {
            minHeight = height
            minSize = size
        }
        if (height <= P720_HEIGHT && size > height720Size) {
            height720Size = size
        }
        if (height > maxHeight || (height == maxHeight && size > maxSize)) {
            maxHeight = height
            maxSize = size
        }
    }

    return FormatSummary(
        title = title,
        durationSeconds = duration,
        minHeight = minHeight,
        minSize = minSize,
        height720Size = height720Size,
        maxHeight = maxHeight,
        maxSize = maxSize,
        entries =
            sizesByHeight.entries
                .sortedBy { it.key }
                .map { FormatEntry(height = it.key, size = it.value) },
    )
}

private const val MIN_VIDEO_HEIGHT = 240
private const val P720_HEIGHT = 720

private fun toFormatInfo(element: JsonObject): YtDlpFormatInfo =
    YtDlpFormatInfo(
        height = element.optInt("height"),
        vcodec = element.optString("vcodec"),
        acodec = element.optString("acodec"),
        fileSize = element.optLong("filesize"),
        fileSizeApprox = element.optLong("filesize_approx"),
        tbr = element.optDouble("tbr"),
    )

/** Exact size when known, otherwise estimated from the bitrate and duration. */
private fun YtDlpFormatInfo.estimatedSize(durationSeconds: Double): Long {
    val exact = fileSize ?: 0L
    if (exact > 0) return exact
    val approximate = fileSizeApprox ?: 0L
    if (approximate > 0) return approximate
    val bitrate = tbr ?: 0.0
    if (bitrate > 0 && durationSeconds > 0) {
        return (bitrate * 1000 / 8 * durationSeconds).toLong()
    }
    return 0L
}

private fun JsonObject.optString(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.optInt(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

private fun JsonObject.optLong(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

private fun JsonObject.optDouble(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull
