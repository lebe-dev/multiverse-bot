@file:Suppress("SwallowedException")

package ru.tinyops.android.multiverse.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.feature.settings.backup.BackupDocumentManager
import ru.tinyops.android.multiverse.feature.settings.backup.BackupImportSummaryDialog
import ru.tinyops.android.multiverse.feature.updater.install.AndroidUpdateInstaller
import ru.tinyops.android.multiverse.feature.updater.ui.UpdateAvailableSheet
import ru.tinyops.android.multiverse.feature.updater.ui.UpdaterPhase
import ru.tinyops.android.multiverse.feature.updater.ui.UpdaterViewModel
import java.io.ByteArrayOutputStream
import java.time.Instant

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface BackupDocumentEntryPoint {
    fun backupDocumentManager(): BackupDocumentManager
}

/** Settings screen with document pickers, cookies, backup, and updater prompts. */
@Composable
fun SettingsRoute(
    appVersion: String,
    gitHash: String,
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    openUpdater: Boolean = false,
    onUpdaterOpened: () -> Unit = {},
    resetHubKey: Int = 0,
    highlightCookie: CookieHighlightRequest? = null,
    onHighlightCookieShown: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    updater: UpdaterViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val updaterState by updater.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val backup =
        remember(context) {
            EntryPointAccessors
                .fromApplication(context.applicationContext, BackupDocumentEntryPoint::class.java)
                .backupDocumentManager()
        }
    val createDocument = remember(backup) { backup.createDocumentContract }
    val openDocument = remember(backup) { backup.openDocumentContract }

    var pendingCookiePlatformKey by rememberSaveable { mutableStateOf<String?>(null) }
    val cookiePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val platform = pendingCookiePlatformKey?.let(Platform::fromKey)?.takeIf { it != Platform.UNKNOWN }
            pendingCookiePlatformKey = null
            if (uri != null && platform != null) {
                scope.launch {
                    val bytes =
                        withContext(Dispatchers.IO) {
                            readCappedBytes(context, uri, MAX_COOKIE_FILE_BYTES)
                        }
                    if (bytes != null) {
                        viewModel.saveCookies(platform, bytes)
                    } else {
                        viewModel.reportCookieImportFailure()
                    }
                }
            }
        }
    val exportPicker =
        rememberLauncherForActivityResult(createDocument) { uri ->
            if (uri != null) viewModel.exportBackup(uri)
        }
    val importPicker =
        rememberLauncherForActivityResult(openDocument) { uri ->
            if (uri != null) viewModel.importBackup(uri)
        }

    val messageText = state.message?.let { settingsMessageText(it) }
    LaunchedEffect(messageText) {
        if (messageText != null) {
            snackbar.showSnackbar(messageText)
            viewModel.dismissMessage()
        }
    }

    LaunchedEffect(updaterState.phase, updaterState.update) {
        when (updaterState.phase) {
            UpdaterPhase.UP_TO_DATE -> {
                snackbar.showSnackbar(context.getString(R.string.settings_up_to_date))
                updater.dismiss()
            }
            UpdaterPhase.FAILED -> {
                if (updaterState.update == null) {
                    val error = updaterState.message ?: context.getString(R.string.settings_unknown)
                    snackbar.showSnackbar(context.getString(R.string.settings_check_failed, error))
                    updater.dismiss()
                }
            }
            else -> Unit
        }
    }

    LaunchedEffect(openUpdater) {
        if (openUpdater) {
            updater.checkForUpdates()
            onUpdaterOpened()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshRecentLogs()
        if (updaterState.phase == UpdaterPhase.PERMISSION_REQUIRED) {
            updater.onPermissionResult()
        }
    }

    val installer = remember(context) { AndroidUpdateInstaller(context) }
    val diagnosticsLog =
        remember(state, appVersion, gitHash) {
            buildDiagnosticsLog(
                state = state,
                appVersion = appVersion,
                gitHash = gitHash,
                device =
                    DeviceDescription(
                        manufacturer = Build.MANUFACTURER,
                        model = Build.MODEL,
                        androidRelease = Build.VERSION.RELEASE,
                        sdk = Build.VERSION.SDK_INT,
                    ),
                now = Instant.now(),
            )
        }

    SettingsScreen(
        state = state,
        appVersion = appVersion,
        gitHash = gitHash,
        modifier = modifier,
        resetHubKey = resetHubKey,
        highlightCookie = highlightCookie,
        onHighlightCookieShown = onHighlightCookieShown,
        snackbarHostState = snackbar,
        header = header,
        callbacks =
            SettingsCallbacks(
                onThemeMode = viewModel::setThemeMode,
                onDefaultQuality = viewModel::setDefaultQuality,
                onPlayerMode = viewModel::setPlayerMode,
                onResumePlaybackMinDuration = viewModel::setResumePlaybackMinDuration,
                onIncludeCaption = viewModel::setIncludeCaption,
                onWifiOnly = viewModel::setWifiOnly,
                onYoutubeEngine = viewModel::setYoutubeEngine,
                onThreadsEngine = viewModel::setThreadsEngine,
                onBrowserUserAgent = viewModel::setBrowserUserAgent,
                onInstagramDownloads = viewModel::setInstagramDownloads,
                onInstagramWatchers = viewModel::setInstagramWatchers,
                onWatchAutoDownload = viewModel::setWatchAutoDownload,
                onYoutubeInterval = viewModel::setYoutubeInterval,
                onStoriesInterval = viewModel::setStoriesInterval,
                onPostsInterval = viewModel::setPostsInterval,
                onBatteryOptimization = { openBatterySettings(context) },
                onRetentionChange = viewModel::setRetention,
                onMaxCacheBytes = viewModel::setMaxCacheBytes,
                onCleanExpired = viewModel::cleanExpiredNow,
                onClearUnpinned = viewModel::clearAllUnpinned,
                onCookieImport = { platform ->
                    pendingCookiePlatformKey = platform.key
                    cookiePicker.launch(arrayOf("text/plain", "application/octet-stream"))
                },
                onCookiePaste = { platform, text -> viewModel.saveCookies(platform, text.toByteArray()) },
                onCookieDelete = viewModel::deleteCookies,
                onExportBackup = { exportPicker.launch(backup.defaultFileName()) },
                onImportBackup = { importPicker.launch(backup.openMimeTypes) },
                onAutoUpdate = viewModel::setAutoUpdate,
                onBetaChannel = viewModel::setBetaChannel,
                onCheckUpdates = updater::checkForUpdates,
                onUpdateYtdlp = viewModel::updateYtdlp,
                onSentryEnabled = viewModel::setSentryEnabled,
                onCopyDiagnostics = {
                    copyToClipboard(context, diagnosticsLog)
                    scope.launch { snackbar.showSnackbar(context.getString(R.string.settings_log_copied)) }
                },
                onShareDiagnostics = { shareLog(context, diagnosticsLog) },
            ),
    )

    if (updaterState.update != null && updaterState.phase != UpdaterPhase.IDLE) {
        UpdateAvailableSheet(
            state = updaterState,
            onDownload = updater::download,
            onInstall = updater::install,
            onOpenPermissionSettings = { context.startActivity(installer.manageUnknownSourcesIntent()) },
            onRetry = updater::checkForUpdates,
            onDismiss = updater::dismiss,
        )
    }

    state.importResult?.let { result ->
        BackupImportSummaryDialog(result = result, onDismiss = viewModel::dismissImportResult)
    }
}

@Composable
private fun settingsMessageText(message: SettingsMessage): String =
    when (message) {
        SettingsMessage.CookiesSaved -> stringResource(R.string.settings_cookie_saved)
        SettingsMessage.CookiesDeleted -> stringResource(R.string.settings_cookie_deleted)
        SettingsMessage.CookieInvalid -> stringResource(R.string.settings_cookie_invalid)
        SettingsMessage.CookieImportFailed -> stringResource(R.string.settings_cookie_import_failed)
        is SettingsMessage.Cleaned -> stringResource(R.string.settings_cleaned, message.removed)
        is SettingsMessage.Cleared -> stringResource(R.string.settings_cleared, message.removed)
        is SettingsMessage.RetentionUpdated ->
            stringResource(R.string.settings_retention_updated, message.recalculated)
        is SettingsMessage.YtdlpUpdated ->
            stringResource(R.string.settings_ytdlp_updated, message.version ?: "?")
        SettingsMessage.YtdlpFailed -> stringResource(R.string.settings_ytdlp_failed)
        SettingsMessage.BackupExported -> stringResource(R.string.settings_backup_exported)
        SettingsMessage.BackupExportFailed -> stringResource(R.string.settings_backup_export_failed)
        SettingsMessage.BackupImportFailed -> stringResource(R.string.settings_backup_import_failed)
    }

private fun openBatterySettings(context: Context) {
    val packageUri = android.net.Uri.parse("package:${context.packageName}")
    val request =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(request) }
        .onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
}

private fun copyToClipboard(
    context: Context,
    text: String,
) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("Multiverse debug log", text))
}

private fun shareLog(
    context: Context,
    text: String,
) {
    val intent =
        Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, text)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching {
        context.startActivity(
            Intent.createChooser(intent, context.getString(R.string.settings_share_log))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

private const val MAX_COOKIE_FILE_BYTES = 2 * 1024 * 1024

private fun readCappedBytes(
    context: Context,
    uri: Uri,
    maxBytes: Int,
): ByteArray? =
    runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes) return@use null
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        }
    }.getOrNull()
