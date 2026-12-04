package ru.tinyops.android.multiverse.core.domain

import kotlinx.coroutines.flow.Flow
import java.time.Duration
import java.time.Instant

/** A media item stored in the local library. */
data class DownloadedMedia(
    val id: String,
    val groupId: String? = null,
    val sourceUrl: String,
    val platform: Platform,
    val title: String,
    /** Caption or description of the source post. */
    val description: String = "",
    val mediaType: MediaType,
    val filePath: String,
    val thumbPath: String? = null,
    val mimeType: String? = null,
    val sizeBytes: Long = 0,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0,
    val createdAt: Instant,
    val expiresAt: Instant? = null,
    val pinned: Boolean = false,
    val exportedToGallery: Boolean = false,
    /** True once the user tapped the item or opened its action menu. */
    val seen: Boolean = false,
) {
    /** True when the item is unpinned and its retention time has passed. */
    fun isExpired(now: Instant): Boolean = !pinned && expiresAt != null && !expiresAt.isAfter(now)

    /** Time left before retention cleanup removes the item. */
    fun remaining(now: Instant): Duration {
        val deadline = expiresAt ?: return Duration.ZERO
        return Duration.between(now, deadline).coerceAtLeast(Duration.ZERO)
    }
}

/** Kind of a queued download. */
enum class DownloadMode {
    VIDEO,
    AUDIO,
    FORMATS,
}

/** Lifecycle state of a download job. */
enum class DownloadStatus {
    QUEUED,
    RUNNING,
    COMPLETED,
    FAILED,
    CANCELLED,
}

/** A download in progress or recently finished. */
data class DownloadJob(
    val id: String,
    val sourceUrl: String,
    val platform: Platform,
    val mode: DownloadMode,
    val quality: Quality,
    val status: DownloadStatus,
    /** Title reported by the backend once the download finished. */
    val title: String = "",
    val progress: Int = 0,
    val errorKind: String? = null,
    val errorMessage: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
)

/** Persists local library entries. */
interface MediaLibraryStore {
    fun observeAll(): Flow<List<DownloadedMedia>>

    suspend fun all(): List<DownloadedMedia>

    suspend fun get(id: String): DownloadedMedia?

    suspend fun save(media: DownloadedMedia)

    suspend fun delete(id: String)

    suspend fun setPinned(
        id: String,
        pinned: Boolean,
    )

    suspend fun markExportedToGallery(id: String)

    suspend fun markSeen(id: String)

    /** Deletes expired unpinned items and returns the removed count. */
    suspend fun deleteExpired(now: Instant): Int

    suspend fun usedBytes(): Long

    /** Deletes library items and returns the removed count. */
    suspend fun deleteAll(includePinned: Boolean): Int
}

/** Persists download jobs and their progress. */
interface DownloadJobStore {
    fun observeActive(): Flow<List<DownloadJob>>

    fun observeAll(): Flow<List<DownloadJob>>

    suspend fun active(): List<DownloadJob>

    suspend fun save(job: DownloadJob)

    suspend fun updateProgress(
        id: String,
        progress: Int,
        status: DownloadStatus,
    )

    suspend fun delete(id: String)

    /** Deletes completed jobs from the download history and returns the removed count. */
    suspend fun deleteCompleted(): Int
}
