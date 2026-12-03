package ru.tinyops.android.multiverse.feature.watchers.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherEvent
import ru.tinyops.android.multiverse.core.usecase.watch.WatcherKind
import ru.tinyops.android.multiverse.feature.watchers.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Stateless Watchers screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchersScreen(
    state: WatchersUiState,
    modifier: Modifier = Modifier,
    callbacks: WatchersCallbacks = WatchersCallbacks(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    var addDialogVisible by remember { mutableStateOf(false) }
    var pendingUnsubscribe by remember { mutableStateOf<WatcherSubscriptionRow?>(null) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.watchers_title)) },
                actions = {
                    IconButton(onClick = callbacks.onRefresh) {
                        Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.watchers_refresh))
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { addDialogVisible = true },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.watchers_add_subscription)) },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding),
        ) {
            if (state.visibleKinds.size > 1) {
                SingleChoiceSegmentedButtonRow(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    state.visibleKinds.forEachIndexed { index, kind ->
                        SegmentedButton(
                            selected = state.selectedKind == kind,
                            onClick = { callbacks.onSelectKind(kind) },
                            shape = SegmentedButtonDefaults.itemShape(index, state.visibleKinds.size),
                        ) {
                            Text(kindLabel(kind))
                        }
                    }
                }
            }

            PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = callbacks.onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        SectionTitle(stringResource(R.string.watchers_subscriptions))
                    }
                    if (state.subscriptions.isEmpty()) {
                        item {
                            EmptyRow(stringResource(R.string.watchers_empty_subscriptions))
                        }
                    }
                    items(state.subscriptions, key = { "${it.kind.name}:${it.id}" }) { row ->
                        SubscriptionCard(row, onUnsubscribe = { pendingUnsubscribe = row })
                    }

                    item {
                        SectionTitle(stringResource(R.string.watchers_recent))
                    }
                    if (state.events.isEmpty()) {
                        item {
                            EmptyRow(stringResource(R.string.watchers_empty_recent))
                        }
                    }
                    items(state.events, key = { it.id }) { event ->
                        EventCard(
                            event = event,
                            onDownload = { callbacks.onDownload(event) },
                            onOpen = { callbacks.onOpen(event) },
                        )
                    }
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
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
    )
}

@Composable
private fun EmptyRow(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 12.dp),
    )
}

@Composable
private fun SubscriptionCard(
    row: WatcherSubscriptionRow,
    onUnsubscribe: () -> Unit,
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.title,
                    style = MaterialTheme.typography.titleSmall,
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
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = event.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (event.subtitle.isNotBlank()) {
                Text(
                    text = event.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = timestampLabel(event.detectedAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDownload) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.watchers_download))
                }
                TextButton(onClick = onOpen) {
                    Icon(
                        Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.watchers_open))
                }
            }
        }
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

    AlertDialog(
        onDismissRequest = { if (!adding) onDismiss() },
        title = { Text(stringResource(R.string.watchers_add_title, kindLabel(kind))) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                singleLine = true,
                enabled = !adding,
                label = { Text(stringResource(R.string.watchers_add_field)) },
                placeholder = { Text(hint) },
                modifier = Modifier.fillMaxWidth(),
            )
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
