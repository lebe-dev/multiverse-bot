package ru.tinyops.android.multiverse.feature.library

import android.Manifest
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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

    fun errorReporter(): ErrorReporter
}

/** Library screen with local viewer and platform actions. */
@Composable
fun LibraryRoute(
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier,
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
    val errorReporter = entryPoint.errorReporter()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var viewerRequest by remember { mutableStateOf<ViewerRequest?>(null) }
    var pendingDelete by remember { mutableStateOf<DownloadedMedia?>(null) }
    var pendingPermissionMedia by remember { mutableStateOf<DownloadedMedia?>(null) }
    var exportAfterPermission by remember { mutableStateOf<DownloadedMedia?>(null) }

    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val media = pendingPermissionMedia
            pendingPermissionMedia = null
            if (granted && media != null) {
                exportAfterPermission = media
            } else if (media != null) {
                scope.launch { snackbar.showSnackbar(context.getString(R.string.library_export_permission)) }
            }
        }

    suspend fun saveToGallery(media: DownloadedMedia) {
        try {
            when (actions.saveToGallery(media)) {
                is ExportResult.Exported -> snackbar.showSnackbar(context.getString(R.string.library_exported))
                ExportResult.PermissionRequired -> {
                    pendingPermissionMedia = media
                    permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
                ExportResult.SourceMissing, is ExportResult.Failed ->
                    snackbar.showSnackbar(context.getString(R.string.library_export_failed))
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            errorReporter.reportError("LibraryRoute", "failed to export media to gallery", error)
            snackbar.showSnackbar(context.getString(R.string.library_export_failed))
        }
    }

    LaunchedEffect(exportAfterPermission) {
        val media = exportAfterPermission ?: return@LaunchedEffect
        exportAfterPermission = null
        saveToGallery(media)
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
                    LibraryEvent.OperationFailed -> context.getString(R.string.library_operation_failed)
                }
            snackbar.showSnackbar(message)
        }
    }

    fun share(media: DownloadedMedia) {
        try {
            val send = actions.share(media, state.includeCaptionOnShare)
            context.startActivity(Intent.createChooser(send, context.getString(R.string.library_share_chooser)))
        } catch (error: Exception) {
            errorReporter.reportError("LibraryRoute", "failed to share media", error)
            scope.launch { snackbar.showSnackbar(context.getString(R.string.library_operation_failed)) }
        }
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
        viewerRequest = viewerFor(media, state.items)
    }

    val callbacks =
        LibraryCallbacks(
            onFilter = viewModel::setFilter,
            onLayout = viewModel::setLayout,
            onOpen = ::openMedia,
            onShare = ::share,
            onSaveToGallery = { media -> scope.launch { saveToGallery(media) } },
            onTogglePin = viewModel::togglePinned,
            onDelete = { pendingDelete = it },
            onOpenOriginal = ::openOriginal,
            onCleanExpired = viewModel::cleanExpired,
        )

    LibraryScreen(
        state = state,
        modifier = modifier,
        callbacks = callbacks,
        snackbarHostState = snackbar,
        header = header,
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
                callbacks = callbacks,
                onDismiss = { viewerRequest = null },
            )
        }
    }

    val deleteRequest = pendingDelete
    if (deleteRequest != null) {
        DeleteMediaDialog(
            media = deleteRequest,
            onConfirm = {
                viewModel.deleteNow(deleteRequest)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

private data class ViewerRequest(
    val ids: List<String>,
    val startId: String,
)

private fun viewerFor(
    media: DownloadedMedia,
    items: List<DownloadedMedia>,
): ViewerRequest {
    val groupId = media.groupId
    val ids =
        if (groupId == null) {
            listOf(media.id)
        } else {
            items.filter { it.groupId == groupId }.map { it.id }
        }
    return ViewerRequest(ids = ids, startId = media.id)
}
