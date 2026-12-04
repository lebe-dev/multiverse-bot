package ru.tinyops.android.multiverse.feature.library

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.tinyops.android.multiverse.core.domain.PlaybackPositionStore
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Loads and stores playback positions without blocking the viewer.
 *
 * Writes go through an application-scoped coroutine so the final position is
 * persisted even when the viewer leaves the composition.
 */
@Singleton
class PlaybackPositionRecorder
    @Inject
    constructor(
        private val store: PlaybackPositionStore,
        private val clock: Clock,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val mutex = Mutex()

        suspend fun position(mediaId: String): Long? = store.position(mediaId)

        /** Stores the position; a position near the end forgets the item instead. */
        fun record(
            mediaId: String,
            positionMs: Long,
            durationMs: Long,
            minDurationMs: Long,
        ) {
            if (durationMs > 0 && durationMs < minDurationMs) {
                scope.launch { mutex.withLock { store.clear(mediaId) } }
                return
            }
            if (durationMs <= 0 || positionMs < MIN_RESUME_POSITION_MS) return
            val completed = positionMs >= durationMs - PLAYBACK_COMPLETION_TAIL_MS
            scope.launch {
                mutex.withLock {
                    if (completed) {
                        store.clear(mediaId)
                    } else {
                        store.save(mediaId, positionMs, clock.instant())
                    }
                }
            }
        }

        fun clear(mediaId: String) {
            scope.launch { mutex.withLock { store.clear(mediaId) } }
        }

        private companion object {
            const val MIN_RESUME_POSITION_MS = 3_000L
        }
    }

internal const val PLAYBACK_COMPLETION_TAIL_MS = 5_000L
