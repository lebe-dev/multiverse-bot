package ru.tinyops.android.multiverse.feature.settings.backup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.tinyops.android.multiverse.core.domain.ImportResult
import ru.tinyops.android.multiverse.feature.settings.R

/** Result dialog of a backup import, ready to be hosted by the Settings screen. */
@Composable
fun BackupImportSummaryDialog(
    result: ImportResult,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = remember(result) { summarizeImport(result) }
    AlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_summary_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (rows.isEmpty()) {
                    Text(
                        stringResource(
                            if (result.settingsApplied) {
                                R.string.backup_summary_settings_only
                            } else {
                                R.string.backup_summary_empty
                            },
                        ),
                    )
                }
                rows.forEach { row -> BackupSummaryRow(row) }
                if (rows.isNotEmpty() && result.settingsApplied) {
                    Text(stringResource(R.string.backup_summary_settings_applied))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.backup_summary_close))
            }
        },
    )
}

@Composable
private fun BackupSummaryRow(row: BackupImportSummaryRow) {
    Column {
        Text(
            stringResource(categoryLabel(row.category)),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            stringResource(
                R.string.backup_summary_counts,
                row.added,
                row.skipped,
                row.failed,
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private fun categoryLabel(category: BackupImportCategory): Int =
    when (category) {
        BackupImportCategory.YOUTUBE -> R.string.backup_summary_youtube
        BackupImportCategory.INSTAGRAM_STORIES -> R.string.backup_summary_stories
        BackupImportCategory.INSTAGRAM_POSTS -> R.string.backup_summary_posts
    }
