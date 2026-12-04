package ru.tinyops.android.multiverse.feature.library

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.MediaType
import java.io.File
import androidx.media3.common.MediaItem as ExoMediaItem

/** Full-screen Media3 viewer for videos, audio, animations, photos, and albums. */
@Composable
fun MediaViewer(
    items: List<DownloadedMedia>,
    initialIndex: Int,
    callbacks: LibraryCallbacks,
    onDismiss: () -> Unit,
) {
    if (items.isEmpty()) return
    val pagerState = rememberPagerState(initialPage = initialIndex.coerceIn(items.indices), pageCount = { items.size })
    val current = items[pagerState.currentPage.coerceIn(items.indices)]

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
            Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
                ViewerTopBar(current = current, onDismiss = onDismiss, callbacks = callbacks)
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f),
                    pageSpacing = 0.dp,
                ) { page ->
                    MediaPage(items[page])
                }
                if (items.size > 1) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${items.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.7f),
                        modifier =
                            Modifier
                                .align(Alignment.CenterHorizontally)
                                .padding(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ViewerTopBar(
    current: DownloadedMedia,
    onDismiss: () -> Unit,
    callbacks: LibraryCallbacks,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier.fillMaxWidth(), color = Color.Black.copy(alpha = 0.55f)) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.library_viewer_close),
                    tint = Color.White,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = current.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formatBytes(current.sizeBytes),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.7f),
                )
            }
            IconButton(onClick = { callbacks.onShare(current) }) {
                Icon(
                    Icons.Rounded.Share,
                    contentDescription = stringResource(R.string.library_action_share),
                    tint = Color.White,
                )
            }
            IconButton(onClick = { callbacks.onSaveToGallery(current) }) {
                Icon(
                    Icons.Rounded.Download,
                    contentDescription = stringResource(R.string.library_action_save_gallery),
                    tint = Color.White,
                )
            }
            IconButton(onClick = { callbacks.onTogglePin(current) }) {
                Icon(
                    Icons.Rounded.PushPin,
                    contentDescription =
                        stringResource(
                            if (current.pinned) R.string.library_action_unpin else R.string.library_action_pin,
                        ),
                    tint = if (current.pinned) MaterialTheme.colorScheme.primary else Color.White,
                )
            }
            IconButton(onClick = { callbacks.onOpenOriginal(current) }) {
                Icon(
                    Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = stringResource(R.string.library_action_open_original),
                    tint = Color.White,
                )
            }
            IconButton(onClick = { callbacks.onDelete(current) }) {
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = stringResource(R.string.library_action_delete),
                    tint = Color.White,
                )
            }
        }
    }
}

@Composable
private fun MediaPage(media: DownloadedMedia) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when (media.mediaType) {
            MediaType.PHOTO ->
                AsyncImage(
                    model = File(media.filePath),
                    contentDescription = media.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            MediaType.AUDIO -> AudioPage(media)
            MediaType.VIDEO, MediaType.ANIMATION -> PlayerPage(media)
        }
    }
}

@Composable
private fun PlayerPage(media: DownloadedMedia) {
    val context = LocalContext.current
    val animation = media.mediaType == MediaType.ANIMATION
    val player =
        remember(media.filePath) {
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(ExoMediaItem.fromUri(Uri.fromFile(File(media.filePath))))
                repeatMode = if (animation) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                volume = if (animation) 0f else 1f
                playWhenReady = true
                prepare()
            }
        }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    AndroidView(
        factory = { viewContext ->
            PlayerView(viewContext).apply {
                this.player = player
                useController = !animation
            }
        },
        update = { view -> view.player = player },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun AudioPage(media: DownloadedMedia) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = media.title,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(120.dp),
        ) {
            PlayerPage(media)
        }
    }
}
