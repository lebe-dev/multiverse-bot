package ru.tinyops.android.multiverse.core.database.store

import ru.tinyops.android.multiverse.core.database.entity.DownloadJobEntity
import ru.tinyops.android.multiverse.core.database.entity.DownloadedMediaEntity
import ru.tinyops.android.multiverse.core.database.entity.PostSubscriptionEntity
import ru.tinyops.android.multiverse.core.database.entity.StorySubscriptionEntity
import ru.tinyops.android.multiverse.core.database.entity.YoutubeSubscriptionEntity
import ru.tinyops.android.multiverse.core.domain.DownloadJob
import ru.tinyops.android.multiverse.core.domain.DownloadMode
import ru.tinyops.android.multiverse.core.domain.DownloadStatus
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.PostSubscription
import ru.tinyops.android.multiverse.core.domain.Quality
import ru.tinyops.android.multiverse.core.domain.StorySubscription
import ru.tinyops.android.multiverse.core.domain.YoutubeSubscription
import java.time.Instant

internal fun YoutubeSubscriptionEntity.toDomain(): YoutubeSubscription =
    YoutubeSubscription(
        channelId = channelId,
        channelName = channelName,
        createdAt = Instant.ofEpochMilli(createdAt),
    )

internal fun StorySubscriptionEntity.toDomain(): StorySubscription =
    StorySubscription(
        username = username,
        createdAt = Instant.ofEpochMilli(createdAt),
    )

internal fun PostSubscriptionEntity.toDomain(): PostSubscription =
    PostSubscription(
        username = username,
        createdAt = Instant.ofEpochMilli(createdAt),
    )

internal fun DownloadedMediaEntity.toDomain(): DownloadedMedia =
    DownloadedMedia(
        id = id,
        groupId = groupId,
        sourceUrl = sourceUrl,
        platform = Platform.fromKey(platform),
        title = title,
        description = description,
        mediaType = mediaTypeOf(mediaType),
        filePath = filePath,
        thumbPath = thumbPath,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        width = width,
        height = height,
        durationMs = durationMs,
        createdAt = Instant.ofEpochMilli(createdAt),
        expiresAt = expiresAt?.let(Instant::ofEpochMilli),
        pinned = pinned,
        exportedToGallery = exportedToGallery,
        seen = seen,
    )

internal fun DownloadedMedia.toEntity(): DownloadedMediaEntity =
    DownloadedMediaEntity(
        id = id,
        groupId = groupId,
        sourceUrl = sourceUrl,
        platform = platform.key,
        title = title,
        description = description,
        mediaType = mediaType.name,
        filePath = filePath,
        thumbPath = thumbPath,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        width = width,
        height = height,
        durationMs = durationMs,
        createdAt = createdAt.toEpochMilli(),
        expiresAt = expiresAt?.toEpochMilli(),
        pinned = pinned,
        exportedToGallery = exportedToGallery,
        seen = seen,
    )

internal fun DownloadJobEntity.toDomain(): DownloadJob =
    DownloadJob(
        id = id,
        sourceUrl = sourceUrl,
        platform = Platform.fromKey(platform),
        mode = modeOf(mode),
        quality = Quality.fromApiValue(quality),
        status = statusOf(status),
        title = title,
        progress = progress,
        errorKind = errorKind,
        errorMessage = errorMessage,
        createdAt = Instant.ofEpochMilli(createdAt),
        updatedAt = Instant.ofEpochMilli(updatedAt),
    )

internal fun DownloadJob.toEntity(): DownloadJobEntity =
    DownloadJobEntity(
        id = id,
        sourceUrl = sourceUrl,
        platform = platform.key,
        mode = mode.name,
        quality = quality.apiValue,
        status = status.name,
        title = title,
        progress = progress,
        errorKind = errorKind,
        errorMessage = errorMessage,
        createdAt = createdAt.toEpochMilli(),
        updatedAt = updatedAt.toEpochMilli(),
    )

private fun mediaTypeOf(value: String): MediaType =
    MediaType.entries.firstOrNull { it.name == value } ?: MediaType.VIDEO

private fun modeOf(value: String): DownloadMode =
    DownloadMode.entries.firstOrNull { it.name == value } ?: DownloadMode.VIDEO

private fun statusOf(value: String): DownloadStatus =
    DownloadStatus.entries.firstOrNull { it.name == value } ?: DownloadStatus.QUEUED
