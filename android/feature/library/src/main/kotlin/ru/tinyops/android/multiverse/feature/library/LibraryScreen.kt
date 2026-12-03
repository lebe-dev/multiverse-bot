package ru.tinyops.android.multiverse.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.MediaType
import ru.tinyops.android.multiverse.core.domain.Platform
import java.io.File

/** Callbacks of the library screen. */
data class LibraryCallbacks(
    val onFilter: (LibraryFilter) -> Unit = {},
    val onLayout: (LibraryLayout) -> Unit = {},
    val onOpen: (DownloadedMedia) -> Unit = {},
    val onShare: (DownloadedMedia) -> Unit = {},
    val onSaveToGallery: (DownloadedMedia) -> Unit = {},
    val onTogglePin: (DownloadedMedia) -> Unit = {},
    val onDelete: (DownloadedMedia) -> Unit = {},
    val onOpenOriginal: (DownloadedMedia) -> Unit = {},
    val onCleanExpired: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    modifier: Modifier = Modifier,
    callbacks: LibraryCallbacks = LibraryCallbacks(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.library_title),
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        Text(
                            text = stringResource(R.string.library_count, state.items.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    LayoutToggle(layout = state.layout, onLayout = callbacks.onLayout)
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { contentPadding ->
        Column(
            modifier =
                Modifier
                    .padding(contentPadding)
                    .fillMaxSize(),
        ) {
            StorageBanner(state = state, onCleanExpired = callbacks.onCleanExpired)
            FilterChips(selected = state.filter, onFilter = callbacks.onFilter)
            if (state.visibleItems.isEmpty()) {
                EmptyLibrary(retentionDays = state.retentionDays, modifier = Modifier.weight(1f))
            } else if (state.layout == LibraryLayout.GRID) {
                LibraryGrid(state = state, callbacks = callbacks)
            } else {
                LibraryList(state = state, callbacks = callbacks)
            }
        }
    }
}

@Composable
private fun LayoutToggle(
    layout: LibraryLayout,
    onLayout: (LibraryLayout) -> Unit,
) {
    Row(modifier = Modifier.padding(end = 8.dp)) {
        IconToggleButton(
            checked = layout == LibraryLayout.GRID,
            onCheckedChange = { if (it) onLayout(LibraryLayout.GRID) },
        ) {
            val tint =
                if (layout == LibraryLayout.GRID) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            Icon(
                imageVector = Icons.Rounded.GridView,
                contentDescription = stringResource(R.string.library_layout_grid),
                tint = tint,
            )
        }
        IconToggleButton(
            checked = layout == LibraryLayout.LIST,
            onCheckedChange = { if (it) onLayout(LibraryLayout.LIST) },
        ) {
            val tint =
                if (layout == LibraryLayout.LIST) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ViewList,
                contentDescription = stringResource(R.string.library_layout_list),
                tint = tint,
            )
        }
    }
}

@Composable
private fun StorageBanner(
    state: LibraryUiState,
    onCleanExpired: () -> Unit,
) {
    val fraction =
        if (state.maxBytes <= 0) 0f else (state.usedBytes.toFloat() / state.maxBytes).coerceIn(0f, 1f)
    ElevatedCard(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Storage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text =
                            stringResource(
                                R.string.library_storage_usage,
                                formatBytes(state.usedBytes),
                                formatBytes(state.maxBytes),
                            ),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = stringResource(R.string.library_retention_days, state.retentionDays),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onCleanExpired) {
                    Text(text = stringResource(R.string.library_clean_expired))
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { fraction },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape),
            )
        }
    }
}

@Composable
private fun FilterChips(
    selected: LibraryFilter,
    onFilter: (LibraryFilter) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(LibraryFilter.entries) { filter ->
            FilterChip(
                selected = filter == selected,
                onClick = { onFilter(filter) },
                label = { Text(text = stringResource(filter.labelRes)) },
            )
        }
    }
}

@Composable
private fun LibraryGrid(
    state: LibraryUiState,
    callbacks: LibraryCallbacks,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 168.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(state.visibleItems, key = { it.id }) { media ->
            LibraryGridCard(media = media, now = state.now, callbacks = callbacks)
        }
    }
}

@Composable
private fun LibraryList(
    state: LibraryUiState,
    callbacks: LibraryCallbacks,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(state.visibleItems, key = { it.id }) { media ->
            LibraryListCard(media = media, now = state.now, callbacks = callbacks)
        }
    }
}

@Composable
internal fun LibraryGridCard(
    media: DownloadedMedia,
    now: java.time.Instant,
    callbacks: LibraryCallbacks,
) {
    ElevatedCard(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable { callbacks.onOpen(media) },
    ) {
        Column {
            Box {
                LibraryThumbnail(
                    media = media,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(1.4f),
                )
                PlatformBadge(
                    platform = media.platform,
                    modifier =
                        Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                )
                ItemMenu(
                    media = media,
                    callbacks = callbacks,
                    modifier = Modifier.align(Alignment.TopEnd),
                )
                TtlBadgeChip(
                    media = media,
                    now = now,
                    modifier =
                        Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp),
                )
            }
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = media.title.ifBlank { media.sourceUrl },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = metaLine(media),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun LibraryListCard(
    media: DownloadedMedia,
    now: java.time.Instant,
    callbacks: LibraryCallbacks,
) {
    ElevatedCard(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable { callbacks.onOpen(media) },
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
                            .size(width = 112.dp, height = 80.dp)
                            .clip(RoundedCornerShape(12.dp)),
                )
                PlatformBadge(
                    platform = media.platform,
                    modifier =
                        Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = media.title.ifBlank { media.sourceUrl },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = metaLine(media),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TtlBadgeChip(media = media, now = now)
                }
            }
            ItemMenu(media = media, callbacks = callbacks)
        }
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
                    MediaType.VIDEO, MediaType.ANIMATION -> MaterialTheme.colorScheme.secondaryContainer
                    MediaType.AUDIO -> MaterialTheme.colorScheme.tertiaryContainer
                    MediaType.PHOTO -> MaterialTheme.colorScheme.surfaceVariant
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val thumbPath = media.thumbPath
        if (thumbPath != null) {
            AsyncImage(
                model = File(thumbPath),
                contentDescription = stringResource(R.string.library_thumbnail),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = media.kindIcon(),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
            )
        }
    }
}

@Composable
private fun TtlBadgeChip(
    media: DownloadedMedia,
    now: java.time.Instant,
    modifier: Modifier = Modifier,
) {
    val badge = ttlBadge(media, now)
    val text =
        when (badge) {
            TtlBadge.Pinned -> stringResource(R.string.library_ttl_pinned)
            TtlBadge.NoLimit -> return
            TtlBadge.ExpiresSoon -> stringResource(R.string.library_ttl_expires_soon)
            is TtlBadge.DaysLeft -> stringResource(R.string.library_ttl_days_left, badge.days)
        }
    val container =
        when (badge) {
            TtlBadge.Pinned -> MaterialTheme.colorScheme.tertiaryContainer
            TtlBadge.ExpiresSoon -> MaterialTheme.colorScheme.errorContainer
            else -> MaterialTheme.colorScheme.surfaceContainerHighest
        }
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = container,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun PlatformBadge(
    platform: Platform,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.55f),
        contentColor = Color.White,
    ) {
        Text(
            text = platform.label(),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun ItemMenu(
    media: DownloadedMedia,
    callbacks: LibraryCallbacks,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = stringResource(R.string.library_action_more),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            MenuItem(R.string.library_action_share, Icons.Rounded.Share) {
                expanded = false
                callbacks.onShare(media)
            }
            MenuItem(R.string.library_action_save_gallery, Icons.Rounded.Download) {
                expanded = false
                callbacks.onSaveToGallery(media)
            }
            MenuItem(
                if (media.pinned) R.string.library_action_unpin else R.string.library_action_pin,
                Icons.Rounded.PushPin,
            ) {
                expanded = false
                callbacks.onTogglePin(media)
            }
            MenuItem(R.string.library_action_open_original, Icons.AutoMirrored.Rounded.OpenInNew) {
                expanded = false
                callbacks.onOpenOriginal(media)
            }
            MenuItem(R.string.library_action_delete, Icons.Rounded.Delete) {
                expanded = false
                callbacks.onDelete(media)
            }
        }
    }
}

@Composable
private fun MenuItem(
    label: Int,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text = stringResource(label)) },
        onClick = onClick,
        leadingIcon = { Icon(imageVector = icon, contentDescription = null) },
    )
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
            modifier = Modifier.size(48.dp),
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

private fun DownloadedMedia.kindIcon(): androidx.compose.ui.graphics.vector.ImageVector =
    when (mediaType) {
        MediaType.VIDEO, MediaType.ANIMATION -> Icons.Rounded.Movie
        MediaType.AUDIO -> Icons.Rounded.MusicNote
        MediaType.PHOTO -> Icons.Rounded.Image
    }

private fun metaLine(media: DownloadedMedia): String {
    val size = formatBytes(media.sizeBytes)
    return when (media.mediaType) {
        MediaType.VIDEO, MediaType.ANIMATION -> {
            if (media.durationMs > 0) "$size · ${formatDuration(media.durationMs)}" else size
        }
        MediaType.AUDIO -> {
            if (media.durationMs > 0) "$size · ${formatDuration(media.durationMs)}" else size
        }
        MediaType.PHOTO -> {
            if (media.width > 0 && media.height > 0) "$size · ${media.width}x${media.height}" else size
        }
    }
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
