package ru.tinyops.android.multiverse.feature.downloader.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.tinyops.android.multiverse.core.domain.DownloadJob
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.feature.downloader.R
import ru.tinyops.android.multiverse.feature.downloader.downloadErrorText
import ru.tinyops.android.multiverse.feature.downloader.platformLabel

/** Home screen entry point that owns the view model, clipboard refresh, and notification permission. */
@Composable
fun HomeRoute(
    modifier: Modifier = Modifier,
    initialUrl: String? = null,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val requestNotifications = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(initialUrl) {
        if (!initialUrl.isNullOrBlank()) viewModel.setUrl(initialUrl)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshClipboard()
    }

    HomeScreen(
        state = state,
        modifier = modifier,
        callbacks =
            HomeCallbacks(
                onUrlChange = viewModel::setUrl,
                onPaste = viewModel::paste,
                onUseClipboard = viewModel::useClipboard,
                onDownloadDefault = {
                    requestNotifications()
                    viewModel.downloadDefault()
                },
                onAudioOnly = {
                    requestNotifications()
                    viewModel.downloadAudio()
                },
                onInspectFormats = viewModel::inspectFormats,
                onDownloadFormat = {
                    requestNotifications()
                    viewModel.downloadFormat(it)
                },
                onCancel = viewModel::cancel,
                onRetry = {
                    requestNotifications()
                    viewModel.retry(it)
                },
                onDismiss = viewModel::dismiss,
                onDismissMessage = viewModel::dismissMessage,
                onDismissSheet = viewModel::dismissSheet,
            ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    modifier: Modifier = Modifier,
    callbacks: HomeCallbacks = HomeCallbacks(),
) {
    val snackbarHostState = remember { SnackbarHostState() }
    state.message?.let { message ->
        LaunchedEffect(message) {
            snackbarHostState.showSnackbar(message)
            callbacks.onDismissMessage()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.home_title),
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        Text(
                            text = stringResource(R.string.home_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        },
    ) { contentPadding ->
        Column(
            modifier =
                Modifier
                    .padding(contentPadding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            UrlCard(state = state, callbacks = callbacks)
            SplitDownloadButton(state = state, callbacks = callbacks)
            if (state.activeJobs.isNotEmpty()) {
                ActiveJobs(jobs = state.activeJobs, callbacks = callbacks)
            } else {
                Text(
                    text = stringResource(R.string.home_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.failedJobs.isNotEmpty()) {
                FailedJobs(jobs = state.failedJobs, callbacks = callbacks)
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    state.sheet?.let { sheet ->
        FormatSheet(sheet = sheet, callbacks = callbacks)
    }
}

@Composable
private fun UrlCard(
    state: HomeUiState,
    callbacks: HomeCallbacks,
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = state.url,
                onValueChange = callbacks.onUrlChange,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag("home_url"),
                label = { Text(stringResource(R.string.home_url_label)) },
                placeholder = { Text(stringResource(R.string.home_url_placeholder)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                trailingIcon = {
                    IconButton(onClick = callbacks.onPaste) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = stringResource(R.string.home_paste),
                        )
                    }
                },
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.platform != Platform.UNKNOWN) {
                    PlatformPill(state.platform)
                }
                if (state.canUseClipboard) {
                    AssistChip(
                        onClick = callbacks.onUseClipboard,
                        label = { Text(stringResource(R.string.home_clipboard)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PlatformPill(platform: Platform) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = platformLabel(platform),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun SplitDownloadButton(
    state: HomeUiState,
    callbacks: HomeCallbacks,
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Button(
            onClick = callbacks.onDownloadDefault,
            enabled = state.canDownload,
            modifier =
                Modifier
                    .weight(1f)
                    .height(56.dp)
                    .testTag("home_download"),
            shape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp, topEnd = 4.dp, bottomEnd = 4.dp),
            contentPadding = PaddingValues(horizontal = 20.dp),
        ) {
            Icon(imageVector = Icons.Rounded.Download, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.home_download, state.defaultQuality.label),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box {
            FilledTonalButton(
                onClick = { expanded = true },
                enabled = state.canDownload,
                modifier =
                    Modifier
                        .height(56.dp)
                        .testTag("home_download_menu"),
                shape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 28.dp, bottomEnd = 28.dp),
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Icon(imageVector = Icons.Rounded.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.home_audio_only)) },
                    leadingIcon = { Icon(Icons.Rounded.MusicNote, contentDescription = null) },
                    onClick = {
                        expanded = false
                        callbacks.onAudioOnly()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.home_inspect_formats)) },
                    leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                    onClick = {
                        expanded = false
                        callbacks.onInspectFormats()
                    },
                )
            }
        }
    }
}

@Composable
private fun ActiveJobs(
    jobs: List<DownloadJob>,
    callbacks: HomeCallbacks,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.home_queue_title),
            style = MaterialTheme.typography.titleMedium,
        )
        jobs.forEach { job ->
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = job.sourceUrl,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = jobStageText(job),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { job.progress.coerceIn(0, 100) / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    IconButton(onClick = { callbacks.onCancel(job) }) {
                        Icon(
                            imageVector = Icons.Rounded.Cancel,
                            contentDescription = stringResource(R.string.download_cancel),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FailedJobs(
    jobs: List<DownloadJob>,
    callbacks: HomeCallbacks,
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.home_failed_title),
            style = MaterialTheme.typography.titleMedium,
        )
        jobs.forEach { job ->
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = job.sourceUrl,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = downloadErrorText(context, job.errorKind),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { callbacks.onRetry(job) }) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.download_retry))
                        }
                        TextButton(onClick = { callbacks.onDismiss(job) }) {
                            Text(stringResource(R.string.download_dismiss))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FormatSheet(
    sheet: FormatSheetState,
    callbacks: HomeCallbacks,
) {
    ModalBottomSheet(onDismissRequest = callbacks.onDismissSheet) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (sheet.loading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    Text(stringResource(R.string.home_formats_loading))
                }
            } else if (sheet.error != null) {
                Text(text = sheet.error, color = MaterialTheme.colorScheme.error)
            } else {
                FormatSheetContent(sheet = sheet, callbacks = callbacks)
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun FormatSheetContent(
    sheet: FormatSheetState,
    callbacks: HomeCallbacks,
) {
    Text(
        text = sheet.title.ifBlank { sheet.url },
        style = MaterialTheme.typography.titleLarge,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    if (sheet.durationSeconds > 0) {
        Text(
            text = stringResource(R.string.home_duration, formatDuration(sheet.durationSeconds)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Text(
        text = stringResource(R.string.home_formats_title),
        style = MaterialTheme.typography.titleMedium,
    )
    HorizontalDivider()
    sheet.entries.forEach { entry ->
        FormatRow(
            resolution = "${entry.height}p",
            size = formatSize(entry.size).ifBlank { stringResource(R.string.home_format_size_unknown) },
            onClick = { callbacks.onDownloadFormat(entry.height) },
        )
    }
    FormatRow(
        resolution = stringResource(R.string.home_format_audio),
        size = "",
        onClick = callbacks.onAudioOnly,
    )
}

@Composable
private fun FormatRow(
    resolution: String,
    size: String,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = resolution, style = MaterialTheme.typography.bodyLarge)
        if (size.isNotBlank()) {
            Text(
                text = size,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun jobStageText(job: DownloadJob): String =
    when {
        job.progress >= 95 -> stringResource(R.string.download_stage_muxing)
        job.progress <= 0 -> stringResource(R.string.download_stage_extracting)
        else -> "${stringResource(R.string.download_stage_downloading)} ${job.progress}%"
    }
