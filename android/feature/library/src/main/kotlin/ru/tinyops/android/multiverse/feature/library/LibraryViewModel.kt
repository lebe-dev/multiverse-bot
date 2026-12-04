package ru.tinyops.android.multiverse.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.MediaLibraryStore
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.usecase.retention.RetentionService
import java.time.Clock
import javax.inject.Inject

/** State holder for the library screen. */
@HiltViewModel
class LibraryViewModel
    @Inject
    constructor(
        private val library: MediaLibraryStore,
        private val retention: RetentionService,
        settings: SettingsRepository,
        clock: Clock,
        private val errorReporter: ErrorReporter = ErrorReporter.NOOP,
    ) : ViewModel() {
        private val filter = MutableStateFlow(LibraryFilter.ALL)
        private val layout = MutableStateFlow(LibraryLayout.GRID)
        private val mutableEvents = MutableSharedFlow<LibraryEvent>(extraBufferCapacity = 8)

        val events: SharedFlow<LibraryEvent> = mutableEvents

        val uiState: StateFlow<LibraryUiState> =
            combine(
                library.observeAll(),
                settings.settings,
                filter,
                layout,
            ) { items, appSettings, activeFilter, activeLayout ->
                LibraryUiState(
                    items = items,
                    filter = activeFilter,
                    layout = activeLayout,
                    usedBytes = items.sumOf { it.sizeBytes },
                    maxBytes = appSettings.maxCacheBytes,
                    retentionDays = appSettings.retentionDays,
                    playerMode = appSettings.playerMode,
                    includeCaptionOnShare = appSettings.includeCaptionOnShare,
                    now = clock.instant(),
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = LibraryUiState(now = clock.instant()),
            )

        fun setFilter(value: LibraryFilter) {
            filter.value = value
        }

        fun setLayout(value: LibraryLayout) {
            layout.value = value
        }

        fun markSeen(media: DownloadedMedia) {
            if (media.seen) return
            viewModelScope.launch {
                try {
                    library.markSeen(media.id)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    errorReporter.reportError(TAG, "failed to mark media as seen", error)
                }
            }
        }

        fun togglePinned(media: DownloadedMedia) =
            perform {
                retention.setPinned(media.id, !media.pinned)
                LibraryEvent.PinChanged(!media.pinned)
            }

        fun deleteNow(media: DownloadedMedia) =
            perform {
                if (retention.deleteNow(media.id)) LibraryEvent.Deleted else null
            }

        fun cleanExpired() =
            perform {
                LibraryEvent.Cleaned(retention.cleanExpiredNow())
            }

        fun deleteAllVideos() =
            perform {
                LibraryEvent.AllVideosDeleted(retention.deleteAllVideos())
            }

        private fun perform(block: suspend () -> LibraryEvent?) {
            viewModelScope.launch {
                try {
                    block()?.let { mutableEvents.emit(it) }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    errorReporter.reportError(TAG, "library operation failed", error)
                    mutableEvents.emit(LibraryEvent.OperationFailed)
                }
            }
        }

        private companion object {
            const val TAG = "LibraryViewModel"
        }
    }
