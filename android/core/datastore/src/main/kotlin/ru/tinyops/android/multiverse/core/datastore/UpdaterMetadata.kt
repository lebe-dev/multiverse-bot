package ru.tinyops.android.multiverse.core.datastore

import kotlinx.coroutines.flow.Flow
import java.time.Instant

/** Cached GitHub Releases response state for the self-updater. */
data class UpdaterMetadata(
    val etag: String? = null,
    val lastCheckedAt: Instant? = null,
)

/** Persists the ETag and last check time of the release feed. */
interface UpdaterMetadataRepository {
    val metadata: Flow<UpdaterMetadata>

    suspend fun current(): UpdaterMetadata

    /** Replaces the stored values; null removes the corresponding entry. */
    suspend fun update(
        etag: String?,
        lastCheckedAt: Instant?,
    )
}
