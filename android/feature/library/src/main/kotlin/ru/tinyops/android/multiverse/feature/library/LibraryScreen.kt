package ru.tinyops.android.multiverse.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import coil3.compose.AsyncImage
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.displayLink
import java.io.File
import java.time.Instant

/** Callbacks of the library screen. */
data class LibraryCallbacks(
    val onFilter: (LibraryFilter) -> Unit = {},
    val onLayout: (LibraryLayout) -> Unit = {},
    val onSeen: (DownloadedMedia) -> Unit = {},
    val onOpen: (DownloadedMedia) -> Unit = {},
    val onShare: (DownloadedMedia) -> Unit = {},
    val onSaveToGallery: (DownloadedMedia) -> Unit = {},
    val onTogglePin: (DownloadedMedia) -> Unit = {},
    val onDelete: (DownloadedMedia) -> Unit = {},
    val onOpenOriginal: (DownloadedMedia) -> Unit = {},
    val onCleanExpired: () -> Unit = {},
    val onDeleteAllVideos: () -> Unit = {},
    val onToggleSelect: (LibraryEntry) -> Unit = {},
    val onSelectAll: () -> Unit = {},
    val onClearSelection: () -> Unit = {},
    val onShareSelected: () -> Unit = {},
    val onSaveSelectedToGallery: () -> Unit = {},
    val onTogglePinSelected: () -> Unit = {},
    val onDeleteSelected: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    callbacks: LibraryCallbacks = LibraryCallbacks(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onChromeVisibilityChanged: (Boolean) -> Unit = {},
) {
    var storageSheetOpen by remember { mutableStateOf(false) }
    var deleteAllVideosOpen by remember { mutableStateOf(false) }
    var actionEntry by remember { mutableStateOf<LibraryEntry?>(null) }

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val isEmpty = state.visibleEntries.isEmpty()
    val chromeState =
        rememberChromeScrollState(
            layout = state.layout,
            filter = state.filter,
            isEmpty = isEmpty,
            listState = listState,
            gridState = gridState,
        )
    val chromeVisible = !chromeState.collapsed && !state.isSelectionMode
    val topBarVisible = !chromeState.collapsed || state.isSelectionMode
    val chromeTransition = updateTransition(topBarVisible, label = "library_chrome")
    LaunchedEffect(chromeVisible) { onChromeVisibilityChanged(chromeVisible) }
    BackHandler(enabled = state.isSelectionMode) { callbacks.onClearSelection() }

    Scaffold(
        modifier = modifier.fillMaxSize().statusBarsPadding(),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            Column(Modifier.fillMaxWidth()) {
                chromeTransition.AnimatedVisibility(
                    visible = { it },
                    enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                    exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
                ) {
                    if (state.isSelectionMode) {
                        SelectionTopBar(
                            count = state.selectedEntries.size,
                            allSelected = state.allVisibleSelected,
                            onSelectAll = callbacks.onSelectAll,
                            onClose = callbacks.onClearSelection,
                        )
                    } else {
                        Column(Modifier.fillMaxWidth()) {
                            header()
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.End,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StoragePillButton(
                                        state = state,
                                        onClick = { storageSheetOpen = true },
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    LayoutToggle(layout = state.layout, onLayout = callbacks.onLayout)
                                }
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (state.isSelectionMode) {
                SelectionActionBar(
                    allPinned = state.allSelectedPinned,
                    onShare = callbacks.onShareSelected,
                    onSaveToGallery = callbacks.onSaveSelectedToGallery,
                    onTogglePin = callbacks.onTogglePinSelected,
                    onDelete = callbacks.onDeleteSelected,
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { contentPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .libraryViewport(contentPadding, chromeTransition)
                    .nestedScroll(chromeState.nestedScrollConnection),
        ) {
            FilterChips(selected = state.filter, onFilter = callbacks.onFilter)
            if (isEmpty) {
                EmptyLibrary(retentionDays = state.retentionDays, modifier = Modifier.weight(1f))
            } else if (state.layout == LibraryLayout.GRID) {
                LibraryGrid(
                    state = state,
                    scrollState = gridState,
                    callbacks = callbacks,
                    onMore = { actionEntry = it },
                )
            } else {
                LibraryList(
                    state = state,
                    scrollState = listState,
                    callbacks = callbacks,
                    onMore = { actionEntry = it },
                )
            }
        }
    }

    if (storageSheetOpen) {
        StorageBottomSheet(
            state = state,
            onCleanExpired = {
                storageSheetOpen = false
                callbacks.onCleanExpired()
            },
            onDeleteAllVideos = {
                storageSheetOpen = false
                deleteAllVideosOpen = true
            },
            onDismiss = { storageSheetOpen = false },
        )
    }

    if (deleteAllVideosOpen) {
        DeleteAllVideosDialog(
            onConfirm = {
                deleteAllVideosOpen = false
                callbacks.onDeleteAllVideos()
            },
            onDismiss = { deleteAllVideosOpen = false },
        )
    }

    actionEntry?.let { entry ->
        MediaActionsSheet(
            entry = entry,
            callbacks = callbacks,
            onDismiss = { actionEntry = null },
        )
    }
}

private fun Modifier.libraryViewport(
    padding: PaddingValues,
    chromeTransition: Transition<Boolean>,
): Modifier =
    padding(
        object : PaddingValues by padding {
            override fun calculateTopPadding() = 0.dp
        },
    ).clipToBounds()
        .layout { measurable, constraints ->
            val top = padding.calculateTopPadding().roundToPx()
            // Move the content below the header while keeping the lazy viewport height stable during animation.
            val reservedTop = if (chromeTransition.currentState && chromeTransition.targetState) top else 0
            val content = measurable.measure(constraints.offset(vertical = -reservedTop))
            layout(constraints.maxWidth, constraints.maxHeight) {
                content.placeWithLayer(0, top)
            }
        }

@Composable
private fun StoragePillButton(
    state: LibraryUiState,
    onClick: () -> Unit,
) {
    val fraction =
        if (state.maxBytes <= 0) 0f else (state.usedBytes.toFloat() / state.maxBytes).coerceIn(0f, 1f)
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.86f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag("library_storage_pill"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Canvas(modifier = Modifier.size(14.dp)) {
                val stroke = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = stroke,
                )
                drawArc(
                    color = primaryColor,
                    startAngle = -90f,
                    sweepAngle = (360f * fraction).coerceAtLeast(if (state.usedBytes > 0) 12f else 0f),
                    useCenter = false,
                    style = stroke,
                )
            }
            Text(
                text = formatBytes(state.usedBytes),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun LayoutToggle(
    layout: LibraryLayout,
    onLayout: (LibraryLayout) -> Unit,
) {
    val gridDesc = stringResource(R.string.library_layout_grid)
    val listDesc = stringResource(R.string.library_layout_list)
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.90f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(end = 12.dp),
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LayoutTogglePill(
                selected = layout == LibraryLayout.GRID,
                icon = Icons.Rounded.GridView,
                description = gridDesc,
                onClick = { onLayout(LibraryLayout.GRID) },
            )
            LayoutTogglePill(
                selected = layout == LibraryLayout.LIST,
                icon = Icons.AutoMirrored.Rounded.ViewList,
                description = listDesc,
                onClick = { onLayout(LibraryLayout.LIST) },
            )
        }
    }
}

@Composable
private fun LayoutTogglePill(
    selected: Boolean,
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    val tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier =
            Modifier
                .size(width = 34.dp, height = 28.dp)
                .clip(CircleShape)
                .background(bg)
                .semantics { contentDescription = description }
                .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun FilterChips(
    selected: LibraryFilter,
    onFilter: (LibraryFilter) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        items(LibraryFilter.entries) { filter ->
            val isSelected = filter == selected
            FilterChip(
                selected = isSelected,
                onClick = { onFilter(filter) },
                label = {
                    Text(
                        text = stringResource(filter.labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                shape = if (isSelected) CircleShape else RoundedCornerShape(12.dp),
                colors =
                    FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.82f),
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                border = null,
            )
        }
    }
}

/**
 * Tracks whether the top chrome should be collapsed for the current scroll gesture.
 *
 * Uses [NestedScrollConnection] so viewport-size changes when the bars collapse or expand do not
 * feed back into the collapsed state at the top or bottom scroll boundaries.
 */
private class ChromeScrollState(
    private val thresholdPx: Float,
) {
    var collapsed by mutableStateOf(false)
        private set
    private var accumulatedDelta = 0f
    private var lastSettledIndex: Int? = null
    private var receivedScrollDelta = false

    val nestedScrollConnection =
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (available.y > 0f && collapsed) {
                    accumulatedDelta += available.y
                    if (accumulatedDelta > thresholdPx) {
                        collapsed = false
                        accumulatedDelta = 0f
                    }
                } else if (available.y != 0f && (available.y > 0f) != collapsed) {
                    accumulatedDelta = 0f
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (consumed.y != 0f) receivedScrollDelta = true
                if (consumed.y < 0f && !collapsed) {
                    accumulatedDelta += consumed.y
                    if (accumulatedDelta < -thresholdPx) {
                        collapsed = true
                        accumulatedDelta = 0f
                    }
                }
                return Offset.Zero
            }
        }

    fun onScrollSettled(
        firstVisibleItemIndex: Int,
        atStart: Boolean,
    ) {
        val previousIndex = lastSettledIndex
        if (atStart) {
            collapsed = false
            accumulatedDelta = 0f
        } else if (!receivedScrollDelta && previousIndex != null && firstVisibleItemIndex > previousIndex) {
            // Accessibility scroll-to-index can jump without dispatching nested scroll deltas.
            collapsed = true
            accumulatedDelta = 0f
        }
        receivedScrollDelta = false
        lastSettledIndex = firstVisibleItemIndex
    }
}

@Composable
private fun rememberChromeScrollState(
    layout: LibraryLayout,
    filter: LibraryFilter,
    isEmpty: Boolean,
    listState: LazyListState,
    gridState: LazyGridState,
): ChromeScrollState {
    val thresholdPx = with(LocalDensity.current) { SCROLL_CHROME_THRESHOLD_DP.dp.toPx() }
    val chromeState = remember(thresholdPx, layout, filter, isEmpty) { ChromeScrollState(thresholdPx) }
    LaunchedEffect(chromeState) {
        if (isEmpty) return@LaunchedEffect
        val isGrid = layout == LibraryLayout.GRID
        val scrollState: ScrollableState = if (isGrid) gridState else listState
        snapshotFlow {
            if (scrollState.isScrollInProgress) {
                null
            } else {
                val index = if (isGrid) gridState.firstVisibleItemIndex else listState.firstVisibleItemIndex
                index to (!scrollState.canScrollBackward && scrollState.canScrollForward)
            }
        }.collect { position ->
            if (position != null) chromeState.onScrollSettled(position.first, position.second)
        }
    }
    return chromeState
}

@Composable
private fun LibraryGrid(
    state: LibraryUiState,
    scrollState: LazyGridState,
    callbacks: LibraryCallbacks,
    onMore: (LibraryEntry) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 164.dp),
        state = scrollState,
        modifier = Modifier.fillMaxSize().testTag("library_grid"),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(state.visibleEntries, key = { it.id }) { entry ->
            LibraryGridCard(
                entry = entry,
                now = state.now,
                isSelectionMode = state.isSelectionMode,
                selected = entry.id in state.selectedEntryIds,
                onOpen = {
                    callbacks.onSeen(entry.primary)
                    callbacks.onOpen(entry.primary)
                },
                onMore = {
                    callbacks.onSeen(entry.primary)
                    onMore(entry)
                },
                onToggleSelect = { callbacks.onToggleSelect(entry) },
            )
        }
    }
}

@Composable
private fun LibraryList(
    state: LibraryUiState,
    scrollState: LazyListState,
    callbacks: LibraryCallbacks,
    onMore: (LibraryEntry) -> Unit,
) {
    LazyColumn(
        state = scrollState,
        modifier = Modifier.fillMaxSize().testTag("library_list"),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(state.visibleEntries, key = { it.id }) { entry ->
            LibraryListCard(
                entry = entry,
                now = state.now,
                isSelectionMode = state.isSelectionMode,
                selected = entry.id in state.selectedEntryIds,
                onOpen = {
                    callbacks.onSeen(entry.primary)
                    callbacks.onOpen(entry.primary)
                },
                onMore = {
                    callbacks.onSeen(entry.primary)
                    onMore(entry)
                },
                onToggleSelect = { callbacks.onToggleSelect(entry) },
            )
        }
    }
}

@Composable
internal fun LibraryGridCard(
    entry: LibraryEntry,
    now: Instant,
    onOpen: () -> Unit,
    onMore: () -> Unit,
    isSelectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {},
) {
    val media = entry.primary
    val containerColor =
        if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.90f)
        }
    val border =
        if (selected) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = border,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .combinedClickable(
                    onClick = if (isSelectionMode) onToggleSelect else onOpen,
                    onLongClick = onToggleSelect,
                ),
    ) {
        Column {
            Box {
                LibraryThumbnail(
                    media = media,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(1.45f),
                )
                thumbCornerLabel(media)?.let { label ->
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.68f),
                        contentColor = Color.White,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                if (entry.isAlbum) {
                    AlbumCountBadge(
                        count = entry.count,
                        modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                    )
                }
                if (entry.showsSeenDot) {
                    SeenDot(modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
                }
            }
            Column(
                modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        text = media.title.ifBlank { displayLink(media.sourceUrl) },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (isSelectionMode) {
                        SelectionIndicatorButton(
                            selected = selected,
                            onClick = onToggleSelect,
                            modifier = Modifier.size(28.dp),
                        )
                    } else {
                        IconButton(onClick = onMore, modifier = Modifier.size(28.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.MoreHoriz,
                                contentDescription = stringResource(R.string.library_action_more),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${media.platform.label()} · ${formatBytes(entry.sizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TtlBadgeText(media = media, now = now)
                }
            }
        }
    }
}

@Composable
internal fun LibraryListCard(
    entry: LibraryEntry,
    now: Instant,
    onOpen: () -> Unit,
    onMore: () -> Unit,
    isSelectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {},
) {
    val media = entry.primary
    val containerColor =
        if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.90f)
        }
    val border =
        if (selected) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = border,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .combinedClickable(
                    onClick = if (isSelectionMode) onToggleSelect else onOpen,
                    onLongClick = onToggleSelect,
                ),
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                LibraryThumbnail(
                    media = media,
                    modifier =
                        Modifier
                            .size(width = 104.dp, height = 74.dp)
                            .clip(RoundedCornerShape(16.dp)),
                )
                thumbCornerLabel(media)?.let { label ->
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.68f),
                        contentColor = Color.White,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                if (entry.isAlbum) {
                    AlbumCountBadge(
                        count = entry.count,
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                    )
                }
                if (entry.showsSeenDot) {
                    SeenDot(modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = media.title.ifBlank { displayLink(media.sourceUrl) },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "${media.platform.label()} · ${formatBytes(entry.sizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TtlBadgeText(media = media, now = now)
                }
            }
            if (isSelectionMode) {
                SelectionIndicatorButton(selected = selected, onClick = onToggleSelect)
            } else {
                IconButton(onClick = onMore) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = stringResource(R.string.library_action_more),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectionIndicatorButton(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(
            imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = if (selected) stringResource(R.string.library_selection_selected) else null,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun SelectionTopBar(
    count: Int,
    allSelected: Boolean,
    onSelectAll: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .testTag("library_selection_top_bar"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.library_selection_close),
            )
        }
        Text(
            text = stringResource(R.string.library_selection_count, count),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
        )
        IconButton(onClick = onSelectAll) {
            val selectAllRes =
                if (allSelected) R.string.library_selection_deselect_all else R.string.library_selection_select_all
            Icon(
                imageVector = if (allSelected) Icons.Rounded.Deselect else Icons.Rounded.SelectAll,
                contentDescription = stringResource(selectAllRes),
            )
        }
    }
}

@Composable
private fun SelectionActionBar(
    allPinned: Boolean,
    onShare: () -> Unit,
    onSaveToGallery: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth().testTag("library_selection_action_bar"),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SelectionActionButton(
                icon = Icons.Rounded.Share,
                label = stringResource(R.string.library_action_share),
                onClick = onShare,
            )
            SelectionActionButton(
                icon = Icons.Rounded.Download,
                label = stringResource(R.string.library_action_save_gallery),
                onClick = onSaveToGallery,
            )
            SelectionActionButton(
                icon = Icons.Rounded.PushPin,
                label = stringResource(if (allPinned) R.string.library_action_unpin else R.string.library_action_pin),
                onClick = onTogglePin,
            )
            SelectionActionButton(
                icon = Icons.Rounded.Delete,
                label = stringResource(R.string.library_action_delete),
                tint = MaterialTheme.colorScheme.error,
                onClick = onDelete,
            )
        }
    }
}

@Composable
private fun SelectionActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
        )
    }
}

@Composable
private fun LibraryThumbnail(
    media: DownloadedMedia,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier.background(
                when (media.mediaType) {
                    MediaType.VIDEO, MediaType.ANIMATION -> MaterialTheme.colorScheme.primaryContainer
                    MediaType.AUDIO -> MaterialTheme.colorScheme.tertiaryContainer
                    MediaType.PHOTO -> MaterialTheme.colorScheme.secondaryContainer
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val model =
            media.thumbPath?.let(::File)
                ?: File(media.filePath).takeIf { media.mediaType == MediaType.PHOTO }
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = stringResource(R.string.library_thumbnail),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = media.kindIcon(),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

@Composable
private fun AlbumCountBadge(
    count: Int,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.68f),
        contentColor = Color.White,
        modifier = modifier,
    ) {
        Text(
            text = stringResource(R.string.library_album_items, count),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun SeenDot(modifier: Modifier = Modifier) {
    val description = stringResource(R.string.library_unseen)
    Box(
        modifier =
            modifier
                .size(10.dp)
                .background(Cobalt, CircleShape)
                .testTag("library_unseen_dot")
                .semantics { contentDescription = description },
    )
}

@Composable
private fun TtlBadgeText(
    media: DownloadedMedia,
    now: Instant,
) {
    when (val badge = ttlBadge(media, now)) {
        TtlBadge.Pinned ->
            Icon(
                imageVector = Icons.Rounded.PushPin,
                contentDescription = stringResource(R.string.library_ttl_pinned),
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(14.dp),
            )
        TtlBadge.NoLimit -> Unit
        TtlBadge.Hidden -> Unit
        TtlBadge.ExpiresSoon ->
            TtlBadgeLabel(
                text = stringResource(R.string.library_ttl_expires_soon),
                color = MaterialTheme.colorScheme.error,
            )
        is TtlBadge.DaysLeft ->
            TtlBadgeLabel(
                text = stringResource(R.string.library_ttl_days_left, badge.days),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
    }
}

@Composable
private fun TtlBadgeLabel(
    text: String,
    color: Color,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = color,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StorageBottomSheet(
    state: LibraryUiState,
    onCleanExpired: () -> Unit,
    onDeleteAllVideos: () -> Unit,
    onDismiss: () -> Unit,
) {
    val fraction =
        if (state.maxBytes <= 0) 0f else (state.usedBytes.toFloat() / state.maxBytes).coerceIn(0f, 1f)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.library_storage_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = stringResource(R.string.library_retention_days, state.retentionDays),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text =
                            stringResource(
                                R.string.library_storage_usage,
                                formatBytes(state.usedBytes),
                                formatBytes(state.maxBytes),
                            ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                    )
                }
            }
            Button(
                onClick = onCleanExpired,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = CircleShape,
            ) {
                Text(text = stringResource(R.string.library_clean_expired))
            }
            Button(
                onClick = onDeleteAllVideos,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = CircleShape,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
            ) {
                Text(text = stringResource(R.string.library_delete_all_videos))
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

/** Confirmation shown before every video in the library is deleted. */
@Composable
internal fun DeleteAllVideosDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.library_delete_all_videos_title)) },
        text = { Text(stringResource(R.string.library_delete_all_videos_body)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.library_delete_all_videos_confirm),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.library_cancel))
            }
        },
    )
}

/** Confirmation shown before a downloaded item is deleted. */
@Composable
internal fun DeleteMediaDialog(
    media: DownloadedMedia,
    count: Int = 1,
    isSelection: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val title =
        when {
            isSelection && count > 1 -> stringResource(R.string.library_delete_selected_title, count)
            count > 1 -> stringResource(R.string.library_delete_album_title)
            else -> stringResource(R.string.library_delete_title)
        }
    val body =
        when {
            isSelection && count > 1 -> stringResource(R.string.library_delete_selected_body)
            count > 1 -> stringResource(R.string.library_delete_album_body, count)
            else ->
                stringResource(
                    R.string.library_delete_body,
                    media.title.ifBlank { displayLink(media.sourceUrl) },
                )
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.library_action_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.library_cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaActionsSheet(
    entry: LibraryEntry,
    callbacks: LibraryCallbacks,
    onDismiss: () -> Unit,
) {
    val media = entry.primary
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = media.title.ifBlank { displayLink(media.sourceUrl) },
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text =
                    listOfNotNull(
                        media.platform.label(),
                        formatBytes(entry.sizeBytes),
                        stringResource(R.string.library_album_items, entry.count).takeIf { entry.isAlbum },
                    ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (media.description.isNotBlank()) {
                Text(
                    text = media.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            SheetActionRow(R.string.library_action_share, Icons.Rounded.Share) {
                onDismiss()
                callbacks.onShare(media)
            }
            SheetActionRow(R.string.library_action_save_gallery, Icons.Rounded.Download) {
                onDismiss()
                callbacks.onSaveToGallery(media)
            }
            SheetActionRow(
                if (entry.pinned) R.string.library_action_unpin else R.string.library_action_pin,
                Icons.Rounded.PushPin,
            ) {
                onDismiss()
                callbacks.onTogglePin(media)
            }
            SheetActionRow(R.string.library_action_open_original, Icons.AutoMirrored.Rounded.OpenInNew) {
                onDismiss()
                callbacks.onOpenOriginal(media)
            }
            SheetActionRow(
                label = R.string.library_action_delete,
                icon = Icons.Rounded.Delete,
                destructive = true,
            ) {
                onDismiss()
                callbacks.onDelete(media)
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun SheetActionRow(
    label: Int,
    icon: ImageVector,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val container =
        if (destructive) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainer
    val content =
        if (destructive) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = container,
        contentColor = content,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                text = stringResource(label),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun EmptyLibrary(
    retentionDays: Long,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Rounded.Movie,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(44.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.library_empty_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.library_empty_body, retentionDays),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun DownloadedMedia.kindIcon(): ImageVector =
    when (mediaType) {
        MediaType.VIDEO, MediaType.ANIMATION -> Icons.Rounded.Movie
        MediaType.AUDIO -> Icons.Rounded.MusicNote
        MediaType.PHOTO -> Icons.Rounded.Image
    }

private fun thumbCornerLabel(media: DownloadedMedia): String? =
    when (media.mediaType) {
        MediaType.VIDEO, MediaType.AUDIO -> if (media.durationMs > 0) formatDuration(media.durationMs) else null
        MediaType.ANIMATION -> "GIF"
        MediaType.PHOTO -> if (media.width > 0 && media.height > 0) "${media.width}x${media.height}" else null
    }

private fun Platform.label(): String =
    when (this) {
        Platform.YOUTUBE -> "YouTube"
        Platform.INSTAGRAM -> "Instagram"
        Platform.TWITTER -> "X"
        Platform.THREADS -> "Threads"
        Platform.GIPHY -> "GIPHY"
        Platform.REDDIT -> "Reddit"
        Platform.UNKNOWN -> "Link"
    }

private val Cobalt = Color(0xFF314AF2)

/** Scroll distance in dp that toggles the collapsed top chrome. */
private const val SCROLL_CHROME_THRESHOLD_DP = 24

private val LibraryFilter.labelRes: Int
    get() =
        when (this) {
            LibraryFilter.ALL -> R.string.library_filter_all
            LibraryFilter.VIDEOS -> R.string.library_filter_videos
            LibraryFilter.ANIMATIONS -> R.string.library_filter_animations
            LibraryFilter.AUDIO -> R.string.library_filter_audio
            LibraryFilter.PHOTOS -> R.string.library_filter_photos
            LibraryFilter.PINNED -> R.string.library_filter_pinned
        }
