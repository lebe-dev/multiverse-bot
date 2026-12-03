package ru.tinyops.android.multiverse.feature.updater.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.tinyops.android.multiverse.feature.updater.R
import java.util.Locale

/**
 * Bottom sheet with release details, download progress, and the install action.
 *
 * The sheet owns no logic: the caller passes the state and the actions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateAvailableSheet(
    state: UpdaterUiState,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Header(state)
            if (state.phase == UpdaterPhase.DOWNLOADING || state.phase == UpdaterPhase.VERIFYING) {
                DownloadProgress(state)
            }
            ReleaseNotes(state)
            StatusText(state)
            Actions(
                state = state,
                onDownload = onDownload,
                onInstall = onInstall,
                onOpenPermissionSettings = onOpenPermissionSettings,
                onRetry = onRetry,
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
private fun Header(state: UpdaterUiState) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.update_sheet_title, state.update?.version?.toString().orEmpty()),
            style = MaterialTheme.typography.titleLarge,
        )
        if (state.update?.isBeta == true) {
            Spacer(Modifier.width(8.dp))
            BetaBadge()
        }
    }
}

@Composable
private fun BetaBadge() {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = MaterialTheme.shapes.small,
    ) {
        Text(
            text = stringResource(R.string.update_beta_badge),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun DownloadProgress(state: UpdaterUiState) {
    val fraction = state.downloadFraction
    if (fraction == null) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    } else {
        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
    }
    Text(
        text =
            stringResource(
                R.string.update_download_progress,
                formatBytes(state.downloadedBytes),
                state.totalBytes?.let { formatBytes(it) } ?: "?",
            ),
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun ReleaseNotes(state: UpdaterUiState) {
    val notes = state.update?.releaseNotes.orEmpty().trim()
    if (notes.isEmpty()) {
        return
    }
    Text(
        text = notes,
        style = MaterialTheme.typography.bodyMedium,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(max = 240.dp)
                .verticalScroll(rememberScrollState()),
    )
}

@Composable
private fun StatusText(state: UpdaterUiState) {
    val text =
        when (state.phase) {
            UpdaterPhase.CHECKING -> stringResource(R.string.update_status_checking)
            UpdaterPhase.VERIFYING -> stringResource(R.string.update_status_verifying)
            UpdaterPhase.UP_TO_DATE -> stringResource(R.string.update_status_up_to_date)
            UpdaterPhase.READY_TO_INSTALL -> stringResource(R.string.update_status_verified)
            UpdaterPhase.PERMISSION_REQUIRED -> stringResource(R.string.update_permission_required)
            UpdaterPhase.INSTALLING -> stringResource(R.string.update_status_installing)
            UpdaterPhase.FAILED ->
                state.message?.let { stringResource(R.string.update_status_failed, it) }
                    ?: stringResource(R.string.update_status_failed_generic)
            else -> null
        }
    if (text != null) {
        Text(text = text, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Actions(
    state: UpdaterUiState,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when (state.phase) {
            UpdaterPhase.UPDATE_AVAILABLE ->
                Button(onClick = onDownload) { Text(stringResource(R.string.update_action_download)) }
            UpdaterPhase.READY_TO_INSTALL, UpdaterPhase.INSTALLING ->
                Button(onClick = onInstall) { Text(stringResource(R.string.update_action_install)) }
            UpdaterPhase.PERMISSION_REQUIRED ->
                Button(onClick = onOpenPermissionSettings) {
                    Text(stringResource(R.string.update_action_open_settings))
                }
            UpdaterPhase.FAILED ->
                Button(onClick = onRetry) { Text(stringResource(R.string.update_action_retry)) }
            else -> Unit
        }
        if (!state.isBusy) {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.update_action_dismiss)) }
        }
    }
}

private fun formatBytes(bytes: Long): String =
    when {
        bytes >= GIB -> String.format(Locale.US, "%.1f GiB", bytes.toDouble() / GIB)
        bytes >= MIB -> String.format(Locale.US, "%.1f MiB", bytes.toDouble() / MIB)
        bytes >= KIB -> String.format(Locale.US, "%.1f KiB", bytes.toDouble() / KIB)
        else -> "$bytes B"
    }

private const val KIB = 1024.0
private const val MIB = KIB * 1024
private const val GIB = MIB * 1024
