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
import kotlinx.coroutines.flow.update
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
        private val selectedEntryIds = MutableStateFlow<Set<String>>(emptySet())
        private val mutableEvents = MutableSharedFlow<LibraryEvent>(extraBufferCapacity = 8)

        val events: SharedFlow<LibraryEvent> = mutableEvents

        val uiState: StateFlow<LibraryUiState> =
            combine(
                library.observeAll(),
                settings.settings,
                filter,
                layout,
                selectedEntryIds,
            ) { items, appSettings, activeFilter, activeLayout, selectedIds ->
                val visibleIds =
                    groupLibraryItems(items)
                        .asSequence()
                        .filter { entry -> entry.items.any { activeFilter.matches(it) } }
                        .map { it.id }
                        .toSet()
                LibraryUiState(
                    items = items,
                    filter = activeFilter,
                    layout = activeLayout,
                    usedBytes = items.sumOf { it.sizeBytes },
                    maxBytes = appSettings.maxCacheBytes,
                    retentionDays = appSettings.retentionDays,
                    playerMode = appSettings.playerMode,
                    resumePlaybackMinDurationMs = appSettings.resumePlaybackMinDurationMs,
                    includeCaptionOnShare = appSettings.includeCaptionOnShare,
                    now = clock.instant(),
                    selectedEntryIds = selectedIds.intersect(visibleIds),
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = LibraryUiState(now = clock.instant()),
            )

        fun setFilter(value: LibraryFilter) {
            if (filter.value != value) {
                filter.value = value
                selectedEntryIds.value = emptySet()
            }
        }

        fun setLayout(value: LibraryLayout) {
            layout.value = value
        }

        fun toggleSelection(entryId: String) {
            val visible = uiState.value.visibleEntries.map { it.id }.toSet()
            if (entryId !in visible) return
            selectedEntryIds.update { current ->
                val active = current.intersect(visible)
                if (entryId in active) active - entryId else active + entryId
            }
        }

        fun selectAllVisible() {
            val visible = uiState.value.visibleEntries.map { it.id }.toSet()
            selectedEntryIds.update { current ->
                if (visible.isNotEmpty() && current.containsAll(visible)) emptySet() else visible
            }
        }

        fun clearSelection() {
            selectedEntryIds.value = emptySet()
        }

        fun markSeen(media: DownloadedMedia) = markSeen(listOf(media))

        fun markSeen(items: List<DownloadedMedia>) {
            val unseen = items.filterNot { it.seen }
            if (unseen.isEmpty()) return
            viewModelScope.launch {
                try {
                    unseen.forEach { library.markSeen(it.id) }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    errorReporter.reportError(TAG, "failed to mark media as seen", error)
                }
            }
        }

        fun togglePinned(media: DownloadedMedia) = togglePinned(listOf(media))

        fun togglePinned(items: List<DownloadedMedia>) {
            if (items.isEmpty()) return
            perform {
                val pinned = !items.all { it.pinned }
                items.forEach { retention.setPinned(it.id, pinned) }
                LibraryEvent.PinChanged(pinned)
            }
        }

        fun deleteNow(media: DownloadedMedia) = deleteItems(listOf(media))

        fun deleteItems(items: List<DownloadedMedia>) =
            perform {
                var removed = false
                items.forEach { media ->
                    if (retention.deleteNow(media.id)) removed = true
                }
                if (removed) LibraryEvent.Deleted else null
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
