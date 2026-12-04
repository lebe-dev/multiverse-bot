package ru.tinyops.android.multiverse.feature.downloader.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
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
import ru.tinyops.android.multiverse.core.domain.displayLink
import ru.tinyops.android.multiverse.feature.downloader.R
import ru.tinyops.android.multiverse.feature.downloader.downloadErrorText
import ru.tinyops.android.multiverse.feature.downloader.platformLabel

/** Home screen entry point that owns the view model, clipboard refresh, and notification permission. */
@Composable
fun HomeRoute(
    header: @Composable () -> Unit,
    jobProgress: @Composable (Float) -> Unit,
    modifier: Modifier = Modifier,
    initialUrl: String? = null,
    viewModel: HomeViewModel = hiltViewModel(),
    background: @Composable (List<DownloadJob>) -> Unit = {},
    onOpenCookieSettings: (Platform) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val downloading = state.activeJobs.isNotEmpty()
    DisposableEffect(view, downloading) {
        val previous = view.keepScreenOn
        view.keepScreenOn = downloading
        onDispose { view.keepScreenOn = previous }
    }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val requestNotifications = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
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
        header = header,
        jobProgress = jobProgress,
        background = { background(state.allJobs) },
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
                onCopyLink = viewModel::copyLink,
                onClearHistory = viewModel::clearHistory,
                onDismissMessage = viewModel::dismissMessage,
                onDismissSheet = viewModel::dismissSheet,
                onMessageAction = { action ->
                    when (action) {
                        is HomeMessageAction.OpenCookieSettings -> onOpenCookieSettings(action.platform)
                    }
                },
            ),
    )
}

@Composable
fun HomeScreen(
    state: HomeUiState,
    header: @Composable () -> Unit,
    jobProgress: @Composable (Float) -> Unit,
    modifier: Modifier = Modifier,
    callbacks: HomeCallbacks = HomeCallbacks(),
    background: @Composable () -> Unit = {},
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val message = state.message
    if (message != null) {
        val action = state.messageAction
        val actionLabel =
            when (action) {
                is HomeMessageAction.OpenCookieSettings -> stringResource(R.string.home_message_settings)
                null -> null
            }
        LaunchedEffect(message, action) {
            val result =
                snackbarHostState.showSnackbar(
                    message = message,
                    actionLabel = actionLabel,
                    withDismissAction = action != null,
                    duration = if (action != null) SnackbarDuration.Long else SnackbarDuration.Short,
                )
            if (result == SnackbarResult.ActionPerformed) {
                action?.let(callbacks.onMessageAction)
            }
            callbacks.onDismissMessage()
        }
    }

    Box(modifier.fillMaxSize()) {
        background()
        HomeContent(state, header, jobProgress, callbacks, snackbarHostState)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeContent(
    state: HomeUiState,
    header: @Composable () -> Unit,
    jobProgress: @Composable (Float) -> Unit,
    callbacks: HomeCallbacks,
    snackbarHostState: SnackbarHostState,
) {
    var confirmClearHistory by remember { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Box(Modifier.fillMaxWidth().statusBarsPadding()) { header() }
        },
    ) { contentPadding ->
        Column(
            modifier =
                Modifier
                    .padding(contentPadding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.canUseClipboard) {
                ClipboardPill(
                    clipboardUrl = state.clipboardUrl.orEmpty(),
                    onClick = callbacks.onUseClipboard,
                )
            }
            LinkComposerCard(state = state, callbacks = callbacks)
            if (state.activeJobs.isNotEmpty()) {
                ActiveQueueSection(jobs = state.activeJobs, callbacks = callbacks, jobProgress = jobProgress)
            }
            if (state.failedJobs.isNotEmpty()) {
                FailedJobsSection(jobs = state.failedJobs, libraryUrls = state.libraryUrls, callbacks = callbacks)
            }
            if (state.recentJobs.isNotEmpty()) {
                RecentDownloadsSection(
                    jobs = state.recentJobs,
                    callbacks = callbacks,
                    onClearHistory = { confirmClearHistory = true },
                )
            }
            if (state.activeJobs.isEmpty() && state.failedJobs.isEmpty() && state.recentJobs.isEmpty()) {
                Text(
                    text = stringResource(R.string.home_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    state.sheet?.let { sheet ->
        FormatSheet(sheet = sheet, callbacks = callbacks)
    }

    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            title = { Text(stringResource(R.string.home_clear_history_title)) },
            text = { Text(stringResource(R.string.home_clear_history_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearHistory = false
                        callbacks.onClearHistory()
                    },
                ) {
                    Text(stringResource(R.string.home_clear_history_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearHistory = false }) {
                    Text(stringResource(R.string.download_cancel))
                }
            },
        )
    }
}

@Composable
private fun ClipboardPill(
    clipboardUrl: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.ContentPaste,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(R.string.home_clipboard),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                text = displayLink(clipboardUrl),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun LinkComposerCard(
    state: HomeUiState,
    callbacks: HomeCallbacks,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.primaryContainer,
        contentColor = scheme.onSurface,
        border = BorderStroke(1.dp, scheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = scheme.surfaceContainerLowest,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth().height(46.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(start = 14.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (state.url.isEmpty()) {
                            Text(
                                text = stringResource(R.string.home_url_placeholder),
                                style =
                                    MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                    ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                maxLines = 1,
                            )
                        }
                        BasicTextField(
                            value = state.url,
                            onValueChange = callbacks.onUrlChange,
                            singleLine = true,
                            textStyle =
                                MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontFamily = FontFamily.Monospace,
                                ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier.fillMaxWidth().testTag("home_url"),
                        )
                    }
                    if (state.url.isNotBlank()) {
                        IconButton(
                            onClick = { callbacks.onUrlChange("") },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.home_clear),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } else {
                        IconButton(
                            onClick = callbacks.onPaste,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = stringResource(R.string.home_paste),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        state.unsupported -> MaterialTheme.colorScheme.error
                                        state.platform != Platform.UNKNOWN -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.outline
                                    },
                                ),
                    )
                    Text(
                        text =
                            when {
                                state.unsupported -> stringResource(R.string.home_unsupported)
                                state.platform != Platform.UNKNOWN -> platformLabel(state.platform)
                                else -> stringResource(R.string.home_ready)
                            },
                        style = MaterialTheme.typography.labelLarge,
                        color =
                            if (state.unsupported) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                    )
                }

                Surface(
                    onClick = callbacks.onInspectFormats,
                    enabled = state.canDownload,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.home_formats),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = stringResource(R.string.home_inspect_formats),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }

            SplitDownloadButton(state = state, callbacks = callbacks)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SplitDownloadButton(
    state: HomeUiState,
    callbacks: HomeCallbacks,
) {
    var expanded by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val withKeyboardHidden = { action: () -> Unit ->
        focusManager.clearFocus()
        keyboard?.hide()
        action()
    }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "split_chevron",
    )
    Box(modifier = Modifier.fillMaxWidth()) {
        SplitButtonLayout(
            modifier = Modifier.fillMaxWidth(),
            leadingButton = {
                SplitButtonDefaults.LeadingButton(
                    onClick = { withKeyboardHidden(callbacks.onDownloadDefault) },
                    enabled = state.canDownload,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("home_download"),
                    colors =
                        ButtonDefaults.buttonColors(
                            disabledContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            disabledContentColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.65f),
                        ),
                ) {
                    Icon(imageVector = Icons.Rounded.Download, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.home_download),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            trailingButton = {
                SplitButtonDefaults.TrailingButton(
                    checked = expanded,
                    onCheckedChange = { expanded = it },
                    enabled = state.canDownload,
                    modifier =
                        Modifier
                            .height(50.dp)
                            .testTag("home_download_menu"),
                    colors =
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            disabledContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                            disabledContentColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.65f),
                        ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier.graphicsLayer { rotationZ = rotation },
                    )
                }
            },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.home_audio_only)) },
                leadingIcon = { Icon(Icons.Rounded.MusicNote, contentDescription = null) },
                onClick = {
                    expanded = false
                    withKeyboardHidden(callbacks.onAudioOnly)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.home_inspect_formats)) },
                leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                onClick = {
                    expanded = false
                    withKeyboardHidden(callbacks.onInspectFormats)
                },
            )
        }
    }
}

@Composable
private fun ActiveQueueSection(
    jobs: List<DownloadJob>,
    callbacks: HomeCallbacks,
    jobProgress: @Composable (Float) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.home_queue_title),
                style = typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
            )
            Text(
                text = stringResource(R.string.home_active_count, jobs.size),
                style = typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = scheme.tertiary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            jobs.forEach { job ->
                ActiveJobCard(
                    job = job,
                    onCopyLink = { callbacks.onCopyLink(job) },
                    onCancel = { callbacks.onCancel(job) },
                    jobProgress = jobProgress,
                )
            }
        }
    }
}

@Composable
private fun ActiveJobCard(
    job: DownloadJob,
    onCopyLink: () -> Unit,
    onCancel: () -> Unit,
    jobProgress: @Composable (Float) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val percent = job.progress.coerceIn(0, 100)
    val progress = percent / 100f
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = scheme.surfaceContainerLow.copy(alpha = 0.90f),
        contentColor = scheme.onSurface,
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            jobProgress(progress)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = jobTitle(job),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = jobStageText(job),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            if (percent > 0) {
                Text(
                    text = "$percent%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.tertiary,
                )
            }
            IconButton(onClick = onCopyLink, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.home_copy_link),
                    modifier = Modifier.size(16.dp),
                )
            }
            IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.download_cancel),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun FailedJobsSection(
    jobs: List<DownloadJob>,
    libraryUrls: Set<String>,
    callbacks: HomeCallbacks,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.home_failed_title).uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            jobs.forEach { job ->
                if (job.sourceUrl in libraryUrls) {
                    DownloadedFailedJobRow(
                        job = job,
                        onCopyLink = { callbacks.onCopyLink(job) },
                        onDismiss = { callbacks.onDismiss(job) },
                    )
                } else {
                    FailedJobRow(
                        job = job,
                        onCopyLink = { callbacks.onCopyLink(job) },
                        onRetry = { callbacks.onRetry(job) },
                        onDismiss = { callbacks.onDismiss(job) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FailedJobRow(
    job: DownloadJob,
    onCopyLink: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = jobTitle(job),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = downloadErrorText(context, job.errorKind),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onCopyLink, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.home_copy_link),
                    modifier = Modifier.size(16.dp),
                )
            }
            IconButton(onClick = onRetry, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.download_retry),
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.download_dismiss),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun DownloadedFailedJobRow(
    job: DownloadJob,
    onCopyLink: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = scheme.surfaceContainerLow.copy(alpha = 0.90f),
        contentColor = scheme.onSurface,
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(scheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = jobTitle(job),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.home_downloaded_item, platformLabel(job.platform)),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onCopyLink, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.home_copy_link),
                    modifier = Modifier.size(16.dp),
                )
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.download_dismiss),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun RecentDownloadsSection(
    jobs: List<DownloadJob>,
    callbacks: HomeCallbacks,
    onClearHistory: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.home_downloaded_title).uppercase(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurfaceVariant,
            )
            TextButton(onClick = onClearHistory) {
                Text(stringResource(R.string.home_clear_history))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            jobs.forEach { job ->
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = scheme.surfaceContainerLow.copy(alpha = 0.90f),
                    contentColor = scheme.onSurface,
                    border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(scheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = scheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = jobTitle(job),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text =
                                    stringResource(
                                        R.string.home_downloaded_item,
                                        platformLabel(job.platform),
                                    ),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = { callbacks.onCopyLink(job) },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = stringResource(R.string.home_copy_link),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun jobTitle(job: DownloadJob): String = job.title.ifBlank { displayLink(job.sourceUrl) }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (sheet.loading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    LoadingIndicator(modifier = Modifier.size(32.dp))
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
        text = sheet.title.ifBlank { displayLink(sheet.url) },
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
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = resolution, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (size.isNotBlank()) {
                Text(
                    text = size,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun segmentedItemShape(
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
private fun jobStageText(job: DownloadJob): String =
    when {
        job.progress >= 95 -> stringResource(R.string.download_stage_muxing)
        job.progress <= 0 -> stringResource(R.string.download_stage_extracting)
        else -> stringResource(R.string.download_stage_downloading)
    }
