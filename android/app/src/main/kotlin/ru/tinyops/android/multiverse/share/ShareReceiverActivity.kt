package ru.tinyops.android.multiverse.share

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import ru.tinyops.android.multiverse.R
import ru.tinyops.android.multiverse.core.domain.DownloadMode
import ru.tinyops.android.multiverse.core.domain.ErrorReporter
import ru.tinyops.android.multiverse.core.domain.FormatEntry
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.Quality
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.usecase.download.DownloadRequest
import ru.tinyops.android.multiverse.core.usecase.download.DownloadService
import ru.tinyops.android.multiverse.feature.downloader.detector.SharedLinkDetector
import ru.tinyops.android.multiverse.feature.downloader.platformLabel
import ru.tinyops.android.multiverse.feature.downloader.ui.formatSize
import ru.tinyops.android.multiverse.feature.downloader.ui.qualityForHeight
import ru.tinyops.android.multiverse.feature.downloader.worker.DownloadEnqueuer
import ru.tinyops.android.multiverse.ui.theme.MultiverseTheme
import javax.inject.Inject

/**
 * Entry point of the Android share sheet: extracts the first supported link from the shared
 * text and offers the quick download actions over the source app.
 */
@AndroidEntryPoint
class ShareReceiverActivity : ComponentActivity() {
    @Inject lateinit var detector: SharedLinkDetector

    @Inject lateinit var service: DownloadService

    @Inject lateinit var enqueuer: DownloadEnqueuer

    @Inject lateinit var settings: SettingsRepository

    @Inject lateinit var errorReporter: ErrorReporter

    private val shareScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val sharedText = intent?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        setContent {
            MultiverseTheme {
                ShareSheetHost(
                    sharedText = sharedText,
                    scope = shareScope,
                    detector = detector,
                    service = service,
                    enqueuer = enqueuer,
                    settings = settings,
                    errorReporter = errorReporter,
                    onClose = { finish() },
                )
            }
        }
    }

    override fun onDestroy() {
        shareScope.cancel()
        super.onDestroy()
    }
}

private sealed interface SharePhase {
    data object Resolving : SharePhase

    data object Unsupported : SharePhase

    data object Ready : SharePhase

    data object LoadingFormats : SharePhase

    data object FormatsFailed : SharePhase

    data class Formats(
        val entries: List<FormatEntry>,
    ) : SharePhase
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShareSheetHost(
    sharedText: String,
    scope: CoroutineScope,
    detector: SharedLinkDetector,
    service: DownloadService,
    enqueuer: DownloadEnqueuer,
    settings: SettingsRepository,
    errorReporter: ErrorReporter,
    onClose: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    var url by remember { mutableStateOf<String?>(null) }
    var platform by remember { mutableStateOf(Platform.UNKNOWN) }
    var quality by remember { mutableStateOf(Quality.default) }
    var phase by remember { mutableStateOf<SharePhase>(SharePhase.Resolving) }

    LaunchedEffect(sharedText) {
        val supported = detector.firstSupportedUrl(sharedText)
        url = supported
        platform = supported?.let { detector.detect(it) } ?: Platform.UNKNOWN
        quality = settings.current().defaultQuality
        phase = if (supported == null) SharePhase.Unsupported else SharePhase.Ready
    }

    fun start(
        mode: DownloadMode,
        selected: Quality?,
    ) {
        val target = url ?: return
        scope.launch {
            try {
                enqueuer.enqueue(DownloadRequest(url = target, mode = mode, quality = selected))
                ShareTargets.reportUsage(context)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorReporter.reportError("ShareReceiver", "failed to enqueue shared download", error)
            }
            onClose()
        }
    }

    fun loadFormats() {
        val target = url ?: return
        phase = SharePhase.LoadingFormats
        scope.launch {
            phase =
                runCatching { service.analyzeFormats(target) }
                    .map {
                        SharePhase.Formats(
                            it.entries.filter {
                                    entry ->
                                entry.height > 0
                            }.sortedByDescending { it.height },
                        )
                    }
                    .getOrElse { SharePhase.FormatsFailed }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = sheetState,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.share_title),
                    style = MaterialTheme.typography.headlineSmall,
                )
                if (platform != Platform.UNKNOWN) PlatformPill(platform)
            }
            url?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            when (val current = phase) {
                SharePhase.Resolving -> LoadingRow(stringResource(R.string.share_resolving))
                SharePhase.Unsupported ->
                    Text(
                        text = stringResource(R.string.share_unsupported),
                        color = MaterialTheme.colorScheme.error,
                    )
                SharePhase.Ready ->
                    QuickActions(
                        quality = quality,
                        onDownload = { start(DownloadMode.VIDEO, quality) },
                        onAudio = { start(DownloadMode.AUDIO, null) },
                        onChooseQuality = { loadFormats() },
                    )
                SharePhase.LoadingFormats -> LoadingRow(stringResource(R.string.share_choose_quality))
                SharePhase.FormatsFailed ->
                    Text(
                        text = stringResource(R.string.share_formats_failed),
                        color = MaterialTheme.colorScheme.error,
                    )
                is SharePhase.Formats ->
                    FormatChoices(
                        entries = current.entries,
                        onPickHeight = { height -> start(DownloadMode.VIDEO, qualityForHeight(height)) },
                        onAudio = { start(DownloadMode.AUDIO, null) },
                    )
            }
            TextButton(
                onClick = onClose,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(stringResource(R.string.share_close))
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun QuickActions(
    quality: Quality,
    onDownload: () -> Unit,
    onAudio: () -> Unit,
    onChooseQuality: () -> Unit,
) {
    Button(onClick = onDownload, modifier = Modifier.fillMaxWidth()) {
        Icon(imageVector = Icons.Rounded.Download, contentDescription = null)
        Spacer(modifier = Modifier.size(8.dp))
        Text(stringResource(R.string.share_download, quality.label))
    }
    OutlinedButton(onClick = onAudio, modifier = Modifier.fillMaxWidth()) {
        Icon(imageVector = Icons.Rounded.MusicNote, contentDescription = null)
        Spacer(modifier = Modifier.size(8.dp))
        Text(stringResource(R.string.share_audio))
    }
    OutlinedButton(onClick = onChooseQuality, modifier = Modifier.fillMaxWidth()) {
        Icon(imageVector = Icons.Rounded.Tune, contentDescription = null)
        Spacer(modifier = Modifier.size(8.dp))
        Text(stringResource(R.string.share_choose_quality))
    }
}

@Composable
private fun FormatChoices(
    entries: List<FormatEntry>,
    onPickHeight: (Int) -> Unit,
    onAudio: () -> Unit,
) {
    HorizontalDivider()
    entries.forEach { entry ->
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable { onPickHeight(entry.height) }
                    .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("${entry.height}p", style = MaterialTheme.typography.bodyLarge)
            Text(
                text = formatSize(entry.size),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onAudio)
                .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(stringResource(R.string.share_audio), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun LoadingRow(label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(24.dp))
        Text(label)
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
