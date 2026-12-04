package ru.tinyops.android.multiverse.feature.library

import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import java.time.Instant

internal val testNow: Instant = Instant.parse("2026-12-03T10:00:00Z")

internal fun testMedia(
    id: String,
    type: MediaType = MediaType.VIDEO,
    pinned: Boolean = false,
    expiresAt: Instant? = testNow.plusSeconds(6 * 86_400 + 12 * 3_600),
    size: Long = 1024,
    groupId: String? = null,
    thumbPath: String? = null,
    title: String = "Item $id",
    seen: Boolean = false,
): DownloadedMedia =
    DownloadedMedia(
        id = id,
        groupId = groupId,
        sourceUrl = "https://example.com/$id",
        platform = Platform.YOUTUBE,
        title = title,
        mediaType = type,
        filePath = "/library/$id/file",
        thumbPath = thumbPath,
        sizeBytes = size,
        durationMs = 65_000,
        createdAt = testNow.minusSeconds(3_600),
        expiresAt = expiresAt,
        pinned = pinned,
        seen = seen,
    )
