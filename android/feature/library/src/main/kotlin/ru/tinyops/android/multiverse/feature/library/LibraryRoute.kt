package ru.tinyops.android.multiverse.feature.library

import android.content.Intent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.PlayerMode
import ru.tinyops.android.multiverse.feature.library.storage.ExportResult
import ru.tinyops.android.multiverse.feature.library.storage.LibraryActions

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface LibraryActionsEntryPoint {
    fun actions(): LibraryActions

    fun playbackPositionRecorder(): PlaybackPositionRecorder

    fun errorReporter(): ErrorReporter
}

/** Library screen with local viewer and platform actions. */
@Composable
fun LibraryRoute(
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    onChromeVisibilityChanged: (Boolean) -> Unit = {},
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val entryPoint =
        remember(context) {
            EntryPointAccessors
                .fromApplication(context.applicationContext, LibraryActionsEntryPoint::class.java)
        }
    val actions = entryPoint.actions()
    val playbackPositionRecorder = entryPoint.playbackPositionRecorder()
    val errorReporter = entryPoint.errorReporter()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var viewerRequest by remember { mutableStateOf<ViewerRequest?>(null) }
    var pendingDelete by remember { mutableStateOf<PendingDelete?>(null) }

    fun groupOf(media: DownloadedMedia): List<DownloadedMedia> {
        val groupId = media.groupId ?: return listOf(media)
        return state.items.filter { it.groupId == groupId }.ifEmpty { listOf(media) }
    }

    suspend fun saveToGallery(items: List<DownloadedMedia>) {
        if (items.isEmpty()) return
        try {
            var allExported = true
            items.forEach { item ->
                when (actions.saveToGallery(item)) {
                    is ExportResult.Exported -> Unit
                    ExportResult.SourceMissing, is ExportResult.Failed -> allExported = false
                }
            }
            snackbar.showSnackbar(
                context.getString(
                    if (allExported) R.string.library_exported else R.string.library_export_failed,
                ),
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            errorReporter.reportError("LibraryRoute", "failed to export media to gallery", error)
            snackbar.showSnackbar(context.getString(R.string.library_export_failed))
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val message =
                when (event) {
                    is LibraryEvent.Cleaned ->
                        if (event.removed == 0) {
                            context.getString(R.string.library_nothing_to_clean)
                        } else {
                            context.getString(R.string.library_cleaned, event.removed)
                        }
                    is LibraryEvent.PinChanged ->
                        context.getString(
                            if (event.pinned) R.string.library_pinned else R.string.library_unpinned,
                        )
                    LibraryEvent.Deleted -> {
                        viewerRequest = null
                        context.getString(R.string.library_deleted)
                    }
                    is LibraryEvent.AllVideosDeleted ->
                        if (event.removed == 0) {
                            context.getString(R.string.library_nothing_to_delete)
                        } else {
                            context.getString(R.string.library_deleted_all, event.removed)
                        }
                    LibraryEvent.OperationFailed -> context.getString(R.string.library_operation_failed)
                }
            snackbar.showSnackbar(message)
        }
    }

    fun share(items: List<DownloadedMedia>) {
        if (items.isEmpty()) return
        try {
            val send = actions.share(items, state.includeCaptionOnShare)
            context.startActivity(Intent.createChooser(send, context.getString(R.string.library_share_chooser)))
        } catch (error: Exception) {
            errorReporter.reportError("LibraryRoute", "failed to share media", error)
            scope.launch { snackbar.showSnackbar(context.getString(R.string.library_operation_failed)) }
        }
    }

    fun markSeen(media: DownloadedMedia) {
        viewModel.markSeen(groupOf(media))
    }

    fun openOriginal(media: DownloadedMedia) {
        try {
            context.startActivity(actions.openOriginal(media))
        } catch (error: Exception) {
            errorReporter.reportWarning("LibraryRoute", "failed to open original URL", error)
            scope.launch { snackbar.showSnackbar(context.getString(R.string.library_open_failed)) }
        }
    }

    fun openMedia(media: DownloadedMedia) {
        if (state.playerMode == PlayerMode.SYSTEM_CHOOSER && media.mediaType == MediaType.VIDEO) {
            try {
                val intent = actions.openExternally(media)
                context.startActivity(
                    Intent
                        .createChooser(intent, context.getString(R.string.library_player_chooser))
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                )
            } catch (error: Exception) {
                errorReporter.reportWarning("LibraryRoute", "failed to open media in a system player", error)
                scope.launch { snackbar.showSnackbar(context.getString(R.string.library_player_open_failed)) }
            }
            return
        }
        viewerRequest = viewerFor(media, state.visibleItems)
    }

    val callbacks =
        LibraryCallbacks(
            onFilter = viewModel::setFilter,
            onLayout = viewModel::setLayout,
            onSeen = ::markSeen,
            onOpen = ::openMedia,
            onShare = { media -> share(groupOf(media)) },
            onSaveToGallery = { media -> scope.launch { saveToGallery(groupOf(media)) } },
            onTogglePin = { media -> viewModel.togglePinned(groupOf(media)) },
            onDelete = { media -> pendingDelete = PendingDelete(groupOf(media), isSelection = false) },
            onOpenOriginal = ::openOriginal,
            onCleanExpired = viewModel::cleanExpired,
            onDeleteAllVideos = viewModel::deleteAllVideos,
            onToggleSelect = { entry -> viewModel.toggleSelection(entry.id) },
            onSelectAll = viewModel::selectAllVisible,
            onClearSelection = viewModel::clearSelection,
            onShareSelected = { share(state.selectedItems) },
            onSaveSelectedToGallery = {
                val selected = state.selectedItems
                if (selected.isNotEmpty()) scope.launch { saveToGallery(selected) }
            },
            onTogglePinSelected = { viewModel.togglePinned(state.selectedItems) },
            onDeleteSelected = {
                val selected = state.selectedItems
                if (selected.isNotEmpty()) pendingDelete = PendingDelete(selected, isSelection = true)
            },
        )

    LibraryScreen(
        state = state,
        modifier = modifier,
        callbacks = callbacks,
        snackbarHostState = snackbar,
        header = header,
        onChromeVisibilityChanged = onChromeVisibilityChanged,
    )

    val request = viewerRequest
    if (request != null) {
        val items = request.ids.mapNotNull { id -> state.items.firstOrNull { it.id == id } }
        if (items.isEmpty()) {
            LaunchedEffect(request) { viewerRequest = null }
        } else {
            MediaViewer(
                items = items,
                initialIndex = items.indexOfFirst { it.id == request.startId }.coerceAtLeast(0),
                resumeThresholdMs = state.resumePlaybackMinDurationMs,
                playbackPositions = playbackPositionRecorder,
                callbacks = callbacks,
                onDismiss = { viewerRequest = null },
            )
        }
    }

    val deleteRequest = pendingDelete
    if (deleteRequest != null && deleteRequest.items.isNotEmpty()) {
        val first = deleteRequest.items.first()
        DeleteMediaDialog(
            media = first,
            count = deleteRequest.items.size,
            isSelection = deleteRequest.isSelection,
            onConfirm = {
                viewModel.deleteItems(deleteRequest.items)
                if (deleteRequest.isSelection) viewModel.clearSelection()
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

private data class PendingDelete(
    val items: List<DownloadedMedia>,
    val isSelection: Boolean,
)

private data class ViewerRequest(
    val ids: List<String>,
    val startId: String,
)

private fun viewerFor(
    media: DownloadedMedia,
    items: List<DownloadedMedia>,
): ViewerRequest = ViewerRequest(ids = items.map { it.id }, startId = media.id)
