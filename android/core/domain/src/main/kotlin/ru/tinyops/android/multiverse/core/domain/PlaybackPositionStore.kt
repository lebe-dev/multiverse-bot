package ru.tinyops.android.multiverse.core.domain

import java.time.Instant

/** Persists the playback position of long media items. */
interface PlaybackPositionStore {
    /** Saved position in milliseconds, or null when playback was not remembered. */
    suspend fun position(mediaId: String): Long?

    suspend fun save(
        mediaId: String,
        positionMs: Long,
        updatedAt: Instant,
    )

    suspend fun clear(mediaId: String)
}
