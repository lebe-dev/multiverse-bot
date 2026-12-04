package ru.tinyops.android.multiverse.feature.watchers.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherEvent
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherKind
import ru.tinyops.android.multiverse.feature.watchers.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Stateless Watchers screen with separate Feed and Sources views. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchersScreen(
    state: WatchersUiState,
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    callbacks: WatchersCallbacks = WatchersCallbacks(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    var mode by rememberSaveable { mutableStateOf(WatchersMode.FEED) }
    var addDialogVisible by remember { mutableStateOf(false) }
    var pendingUnsubscribe by remember { mutableStateOf<WatcherSubscriptionRow?>(null) }
    val addSubscriptionVisible = showsAddSubscription(mode, state.subscriptions)

    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            Column(Modifier.fillMaxWidth().statusBarsPadding()) {
                header()
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                ) {
                    Surface(
                        onClick = callbacks.onRefresh,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.90f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(end = 12.dp).size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.watchers_refresh),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            if (addSubscriptionVisible) {
                ExtendedFloatingActionButton(
                    onClick = { addDialogVisible = true },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.watchers_add_subscription)) },
                    shape = RoundedCornerShape(18.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding),
        ) {
            WatchersModeSwitcher(
                mode = mode,
                feedCount = state.events.size,
                sourcesCount = state.subscriptions.size,
                onModeChange = { mode = it },
            )

            if (state.visibleKinds.size > 1) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    items(state.visibleKinds) { kind ->
                        val isSelected = state.selectedKind == kind
                        FilterChip(
                            selected = isSelected,
                            onClick = { callbacks.onSelectKind(kind) },
                            label = { Text(kindLabel(kind)) },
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

            PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = callbacks.onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                if (mode == WatchersMode.FEED) {
                    FeedList(
                        events = state.events,
                        addActionVisible = addSubscriptionVisible,
                        onDownload = callbacks.onDownload,
                        onOpen = callbacks.onOpen,
                    )
                } else {
                    SourcesList(
                        subscriptions = state.subscriptions,
                        onUnsubscribe = { pendingUnsubscribe = it },
                    )
                }
            }
        }
    }

    if (addDialogVisible) {
        AddSubscriptionDialog(
            kind = state.selectedKind,
            adding = state.adding,
            onDismiss = { addDialogVisible = false },
            onAdd = callbacks.onSubscribe,
        )
    }

    val unsubscribe = pendingUnsubscribe
    if (unsubscribe != null) {
        ConfirmUnsubscribeDialog(
            row = unsubscribe,
            onDismiss = { pendingUnsubscribe = null },
            onConfirm = {
                callbacks.onUnsubscribe(it)
                pendingUnsubscribe = null
            },
        )
    }
}

@Composable
private fun WatchersModeSwitcher(
    mode: WatchersMode,
    feedCount: Int,
    sourcesCount: Int,
    onModeChange: (WatchersMode) -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.90f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            ModePillTab(
                label = stringResource(R.string.watchers_mode_feed),
                count = feedCount,
                selected = mode == WatchersMode.FEED,
                onClick = { onModeChange(WatchersMode.FEED) },
                modifier = Modifier.weight(1f),
            )
            ModePillTab(
                label = stringResource(R.string.watchers_mode_sources),
                count = sourcesCount,
                selected = mode == WatchersMode.SOURCES,
                onClick = { onModeChange(WatchersMode.SOURCES) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ModePillTab(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier =
            modifier
                .height(38.dp)
                .clip(CircleShape)
                .background(bg)
                .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = fg,
        )
        Spacer(modifier = Modifier.width(6.dp))
        Surface(
            shape = CircleShape,
            color = fg.copy(alpha = 0.16f),
            contentColor = fg,
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
private fun FeedList(
    events: List<WatcherEvent>,
    addActionVisible: Boolean,
    onDownload: (WatcherEvent) -> Unit,
    onOpen: (WatcherEvent) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = 18.dp,
                end = 18.dp,
                top = 8.dp,
                bottom = if (addActionVisible) 92.dp else 24.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (events.isEmpty()) {
            item { EmptyRow(stringResource(R.string.watchers_empty_recent)) }
        }
        items(events, key = { it.id }) { event ->
            EventCard(
                event = event,
                onDownload = { onDownload(event) },
                onOpen = { onOpen(event) },
            )
        }
    }
}

@Composable
private fun SourcesList(
    subscriptions: List<WatcherSubscriptionRow>,
    onUnsubscribe: (WatcherSubscriptionRow) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (subscriptions.isEmpty()) {
            item { EmptyRow(stringResource(R.string.watchers_empty_subscriptions)) }
        }
        itemsIndexed(subscriptions, key = { _, row -> "${row.kind.name}:${row.id}" }) { index, row ->
            SubscriptionCard(
                row = row,
                shape = watcherSegmentedShape(index, subscriptions.size),
                onUnsubscribe = { onUnsubscribe(row) },
            )
        }
    }
}

@Composable
private fun EmptyRow(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 20.dp, horizontal = 4.dp),
    )
}

@Composable
private fun SubscriptionCard(
    row: WatcherSubscriptionRow,
    shape: RoundedCornerShape,
    onUnsubscribe: () -> Unit,
) {
    val isInstagram = row.kind != WatcherKind.YOUTUBE
    val avatarBg =
        if (isInstagram) {
            MaterialTheme.colorScheme.tertiaryContainer
        } else {
            MaterialTheme.colorScheme.primaryContainer
        }
    val avatarFg =
        if (isInstagram) {
            MaterialTheme.colorScheme.onTertiaryContainer
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer
        }

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.90f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(avatarBg),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = row.title.trim().take(2).uppercase(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = avatarFg,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                row.subtitle?.takeIf { it.isNotBlank() }?.let { subtitle ->
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = lastCheckedLabel(row.lastChecked),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onUnsubscribe) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.watchers_unsubscribe),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun EventCard(
    event: WatcherEvent,
    onDownload: () -> Unit,
    onOpen: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.90f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = event.subtitle.ifBlank { kindLabel(event.kind) },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = timestampLabel(event.detectedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = event.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onOpen, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                    Icon(
                        Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.watchers_open))
                }
                FilledTonalButton(
                    onClick = onDownload,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.watchers_download))
                }
            }
        }
    }
}

private fun watcherSegmentedShape(
    index: Int,
    count: Int,
): RoundedCornerShape {
    val outer = 24.dp
    val inner = 8.dp
    return when {
        count <= 1 -> RoundedCornerShape(outer)
        index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
        index == count - 1 ->
            RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
        else -> RoundedCornerShape(inner)
    }
}

@Composable
private fun AddSubscriptionDialog(
    kind: WatcherKind,
    adding: Boolean,
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf(false) }

    LaunchedEffect(adding, submitted) {
        if (submitted && !adding) {
            submitted = false
            onDismiss()
        }
    }

    val hint =
        if (kind == WatcherKind.YOUTUBE) {
            stringResource(R.string.watchers_add_hint_youtube)
        } else {
            stringResource(R.string.watchers_add_hint_instagram)
        }

    val examples =
        if (kind == WatcherKind.YOUTUBE) {
            listOf(
                stringResource(R.string.watchers_add_example_youtube_handle),
                stringResource(R.string.watchers_add_example_youtube_handle_url),
                stringResource(R.string.watchers_add_example_youtube_channel_url),
                stringResource(R.string.watchers_add_example_youtube_channel_id),
                stringResource(R.string.watchers_add_example_youtube_custom_url),
            )
        } else {
            listOf(
                stringResource(R.string.watchers_add_example_instagram_handle),
                stringResource(R.string.watchers_add_example_instagram_url),
            )
        }

    AlertDialog(
        onDismissRequest = { if (!adding) onDismiss() },
        title = { Text(stringResource(R.string.watchers_add_title, kindLabel(kind))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    singleLine = true,
                    enabled = !adding,
                    label = { Text(stringResource(R.string.watchers_add_field)) },
                    placeholder = { Text(hint) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = stringResource(R.string.watchers_add_accepted_formats),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    examples.forEach { example ->
                        Text(
                            text = example,
                            style =
                                MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                if (kind != WatcherKind.YOUTUBE) {
                    Text(
                        text = stringResource(R.string.watchers_instagram_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    submitted = true
                    onAdd(input.trim())
                },
                enabled = !adding && input.isNotBlank(),
            ) {
                if (adding) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.watchers_add))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !adding) {
                Text(stringResource(R.string.watchers_cancel))
            }
        },
    )
}

@Composable
private fun ConfirmUnsubscribeDialog(
    row: WatcherSubscriptionRow,
    onDismiss: () -> Unit,
    onConfirm: (WatcherSubscriptionRow) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.watchers_unsubscribe_title, row.title)) },
        text = { Text(stringResource(R.string.watchers_unsubscribe_body)) },
        confirmButton = {
            TextButton(onClick = { onConfirm(row) }) {
                Text(stringResource(R.string.watchers_unsubscribe))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.watchers_cancel))
            }
        },
    )
}

@Composable
private fun kindLabel(kind: WatcherKind): String =
    stringResource(
        when (kind) {
            WatcherKind.YOUTUBE -> R.string.watchers_tab_youtube
            WatcherKind.INSTAGRAM_STORIES -> R.string.watchers_tab_stories
            WatcherKind.INSTAGRAM_POSTS -> R.string.watchers_tab_posts
        },
    )

@Composable
private fun lastCheckedLabel(instant: Instant?): String {
    if (instant == null) return stringResource(R.string.watchers_never_checked)
    return stringResource(R.string.watchers_last_checked, timestampLabel(instant))
}

private fun timestampLabel(instant: Instant): String =
    DateTimeFormatter
        .ofLocalizedDateTime(FormatStyle.SHORT)
        .withZone(ZoneId.systemDefault())
        .format(instant)
