package ru.tinyops.android.multiverse.core.usecase.retention

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.MediaLibraryStore
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

/** What one maintenance pass removed. */
data class RetentionReport(
    val expiredItems: Int = 0,
    val quotaEvictions: Int = 0,
    val missingFileRows: Int = 0,
    val orphanScratchDirectories: Int = 0,
) {
    val removedTotal: Int
        get() = expiredItems + quotaEvictions + missingFileRows
}

/** Result of the app-start sweep. */
data class StartupSweepReport(
    val orphanScratchDirectories: Int = 0,
    val missingFileRows: Int = 0,
)

/**
 * Applies the temporary library retention policy: TTL expiry, storage quota, pinning,
 * and cleanup of leftovers from interrupted downloads.
 */
class RetentionService(
    private val library: MediaLibraryStore,
    private val settings: SettingsRepository,
    private val files: LibraryFileStore,
    private val clock: Clock = Clock.systemUTC(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    /** Expiry timestamp for an item created at [createdAt], using the current retention setting. */
    suspend fun expiryFor(createdAt: Instant): Instant {
        val days = settings.current().retentionDays.coerceAtLeast(1)
        return createdAt.plus(days, ChronoUnit.DAYS)
    }

    /** Expiry timestamp counted from now, for a download that just finished. */
    suspend fun defaultExpiry(): Instant = expiryFor(clock.instant())

    /** Deletes every expired unpinned item and returns the removed count. */
    suspend fun cleanExpiredNow(): Int = deleteExpired(clock.instant())

    /** Deletes every unpinned item regardless of expiry and returns the removed count. */
    suspend fun clearAllUnpinned(): Int {
        val items = withContext(ioDispatcher) { library.all() }.filterNot { it.pinned }
        return deleteItems(items)
    }

    /** Deletes one item, including pinned items, and returns true when it existed. */
    suspend fun deleteNow(id: String): Boolean {
        val media = withContext(ioDispatcher) { library.get(id) } ?: return false
        deleteItems(listOf(media))
        return true
    }

    /** Deletes every video, including pinned ones, and returns the removed count. */
    suspend fun deleteAllVideos(): Int {
        val items = withContext(ioDispatcher) { library.all() }.filter { it.mediaType == MediaType.VIDEO }
        return deleteItems(items)
    }

    suspend fun setPinned(
        id: String,
        pinned: Boolean,
    ) {
        withContext(ioDispatcher) { library.setPinned(id, pinned) }
    }

    /**
     * Recomputes expiry for every unpinned item from its download time and the new
     * retention period. Returns the number of changed rows.
     */
    suspend fun recalculateExpiryForUnpinned(newDays: Long): Int {
        require(newDays > 0) { "retention must be at least one day" }
        val items = withContext(ioDispatcher) { library.all() }.filterNot { it.pinned }
        var changed = 0
        items.forEach { media ->
            val expiry = media.createdAt.plus(newDays, ChronoUnit.DAYS)
            if (expiry != media.expiresAt) {
                withContext(ioDispatcher) { library.save(media.copy(expiresAt = expiry)) }
                changed++
            }
        }
        return changed
    }

    /**
     * Evicts the oldest unpinned items until the library fits the quota. Expired items
     * are removed first, then items with the earliest expiry. Returns the evicted count.
     */
    suspend fun enforceQuota(maxBytes: Long? = null): Int {
        val limit = maxBytes ?: settings.current().maxCacheBytes
        if (limit <= 0) return 0
        val items = withContext(ioDispatcher) { library.all() }
        var used = items.sumOf { it.sizeBytes }
        if (used <= limit) return 0

        val candidates =
            items
                .filterNot { it.pinned }
                .sortedWith(compareBy({ it.expiresAt ?: Instant.MAX }, { it.createdAt }))

        var evicted = 0
        for (media in candidates) {
            if (used <= limit) break
            deleteItems(listOf(media))
            used -= media.sizeBytes
            evicted++
        }
        return evicted
    }

    /** Removes database rows whose backing file disappeared outside the app. */
    suspend fun reconcileMissingFiles(): Int =
        withContext(ioDispatcher) {
            val missing = library.all().filterNot { files.exists(it.filePath) }
            missing.forEach { media ->
                files.deleteFiles(listOfNotNull(media.thumbPath))
                files.deleteItemDirectory(media.id)
                library.delete(media.id)
            }
            missing.size
        }

    /** Startup sweep: stale scratch directories and rows without files. */
    suspend fun startupSweep(now: Instant = clock.instant()): StartupSweepReport =
        withContext(ioDispatcher) {
            val scratch = files.sweepScratch(now.minus(SCRATCH_MAX_AGE))
            val missingRows = reconcileMissingFiles()
            StartupSweepReport(orphanScratchDirectories = scratch, missingFileRows = missingRows)
        }

    /** Full cleanup pass used by the periodic worker: expiry, missing files, quota. */
    suspend fun runMaintenance(now: Instant = clock.instant()): RetentionReport =
        withContext(ioDispatcher) {
            val expired = deleteExpired(now)
            val missingRows = reconcileMissingFiles()
            val scratch = files.sweepScratch(now.minus(SCRATCH_MAX_AGE))
            val evicted = enforceQuota()
            RetentionReport(
                expiredItems = expired,
                quotaEvictions = evicted,
                missingFileRows = missingRows,
                orphanScratchDirectories = scratch,
            )
        }

    private suspend fun deleteExpired(now: Instant): Int {
        val expired = withContext(ioDispatcher) { library.all() }.filter { it.isExpired(now) }
        return deleteItems(expired)
    }

    private suspend fun deleteItems(items: List<DownloadedMedia>): Int {
        var removed = 0
        items.forEach { media ->
            withContext(ioDispatcher) {
                files.deleteFiles(listOfNotNull(media.filePath, media.thumbPath))
                files.deleteItemDirectory(media.id)
                library.delete(media.id)
            }
            removed++
        }
        return removed
    }

    companion object {
        /** Scratch work older than this is considered abandoned. */
        val SCRATCH_MAX_AGE: Duration = Duration.ofHours(2)
    }
}
