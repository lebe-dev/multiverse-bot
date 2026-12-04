package ru.tinyops.android.multiverse.feature.library

import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.PlayerMode
import ru.tinyops.android.multiverse.core.domain.Retention
import java.time.Duration
import java.time.Instant
import java.util.Locale

/** Filter chips of the library screen. */
enum class LibraryFilter {
    ALL,
    VIDEOS,
    ANIMATIONS,
    AUDIO,
    PHOTOS,
    PINNED,
    ;

    fun matches(media: DownloadedMedia): Boolean =
        when (this) {
            ALL -> true
            VIDEOS -> media.mediaType == MediaType.VIDEO
            ANIMATIONS -> media.mediaType == MediaType.ANIMATION
            AUDIO -> media.mediaType == MediaType.AUDIO
            PHOTOS -> media.mediaType == MediaType.PHOTO
            PINNED -> media.pinned
        }
}

/** Layout of the library content. */
enum class LibraryLayout {
    GRID,
    LIST,
}

/** Remaining retention time shown on a library card. */
sealed interface TtlBadge {
    data object Pinned : TtlBadge

    data object NoLimit : TtlBadge

    data object ExpiresSoon : TtlBadge

    /** Remaining time is not shown until the item is close to expiry. */
    data object Hidden : TtlBadge

    data class DaysLeft(
        val days: Long,
    ) : TtlBadge
}

/** Snapshot rendered by the library screen. */
data class LibraryUiState(
    val items: List<DownloadedMedia> = emptyList(),
    val filter: LibraryFilter = LibraryFilter.ALL,
    val layout: LibraryLayout = LibraryLayout.GRID,
    val usedBytes: Long = 0,
    val maxBytes: Long = AppSettings.DEFAULT_MAX_CACHE_BYTES,
    val retentionDays: Long = Retention.default.days,
    val playerMode: PlayerMode = PlayerMode.BUILT_IN,
    val includeCaptionOnShare: Boolean = true,
    val now: Instant = Instant.EPOCH,
) {
    /** Items matching the active filter. */
    val visibleItems: List<DownloadedMedia>
        get() = items.filter { filter.matches(it) }

    val isEmpty: Boolean
        get() = items.isEmpty()
}

/** One-off messages emitted by the library view model. */
sealed interface LibraryEvent {
    data class Cleaned(
        val removed: Int,
    ) : LibraryEvent

    data class PinChanged(
        val pinned: Boolean,
    ) : LibraryEvent

    data object Deleted : LibraryEvent

    data class AllVideosDeleted(
        val removed: Int,
    ) : LibraryEvent

    data object OperationFailed : LibraryEvent
}

/** TTL badge for an item at a given instant. */
fun ttlBadge(
    media: DownloadedMedia,
    now: Instant,
): TtlBadge {
    if (media.pinned) return TtlBadge.Pinned
    val expiresAt = media.expiresAt ?: return TtlBadge.NoLimit
    val remaining = Duration.between(now, expiresAt)
    if (remaining.isNegative || remaining.isZero) return TtlBadge.ExpiresSoon
    val days = remaining.seconds / SECONDS_PER_DAY
    return when {
        days <= 0 -> TtlBadge.ExpiresSoon
        days > VISIBLE_TTL_DAYS -> TtlBadge.Hidden
        else -> TtlBadge.DaysLeft(days)
    }
}

/** Human readable file size with one decimal for units above bytes. */
fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble() / 1024
    var index = 0
    while (value >= 1024 && index < units.lastIndex) {
        value /= 1024
        index++
    }
    val text = String.format(Locale.US, "%.1f", value).removeSuffix(".0")
    return "$text ${units[index]}"
}

/** Duration as m:ss or h:mm:ss. */
fun formatDuration(durationMs: Long): String {
    if (durationMs <= 0) return "0:00"
    val totalSeconds = durationMs / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

private const val SECONDS_PER_DAY = 86_400L
private const val VISIBLE_TTL_DAYS = 3L
