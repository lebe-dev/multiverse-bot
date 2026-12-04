@file:androidx.media3.common.util.UnstableApi

package ru.tinyops.android.multiverse.feature.library

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.net.Uri
import android.util.TypedValue
import android.view.View
import android.view.Window
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SubtitlesOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.MediaType
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import android.graphics.Color as AndroidColor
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

    var chromeVisible by remember { mutableStateOf(true) }
    var interactionAt by remember { mutableLongStateOf(0L) }
    val showChrome = {
        chromeVisible = true
        interactionAt = System.currentTimeMillis()
    }
    val toggleChrome = {
        if (chromeVisible) chromeVisible = false else showChrome()
    }

    LaunchedEffect(chromeVisible, interactionAt) {
        if (chromeVisible) {
            delay(CHROME_TIMEOUT_MS)
            chromeVisible = false
        }
    }

    val view = LocalView.current
    DisposableEffect(view) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        HideSystemBars()
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                pageSpacing = 0.dp,
            ) { page ->
                MediaPage(
                    media = items[page],
                    chromeVisible = chromeVisible,
                    onToggleChrome = toggleChrome,
                    onInteraction = showChrome,
                )
            }
            AnimatedVisibility(
                visible = chromeVisible,
                modifier = Modifier.align(Alignment.TopCenter),
                enter = fadeIn() + slideInVertically(initialOffsetY = { -it }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { -it }),
            ) {
                ViewerTopBar(current = current, onDismiss = onDismiss, callbacks = callbacks)
            }
            if (current.mediaType == MediaType.VIDEO || current.mediaType == MediaType.AUDIO) {
                AnimatedVisibility(
                    visible = chromeVisible,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 72.dp),
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    if (items.size > 1) {
                        Text(
                            text = "${pagerState.currentPage + 1} / ${items.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Hides the system bars while the viewer is open and restores them on exit. */
@Composable
private fun HideSystemBars() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = view.dialogWindow() ?: view.activityWindow()
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val previousBehavior = controller?.systemBarsBehavior
        if (controller != null) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (controller != null) {
                controller.show(WindowInsetsCompat.Type.systemBars())
                previousBehavior?.let { controller.systemBarsBehavior = it }
            }
        }
    }
}

private fun View.dialogWindow(): Window? {
    var current: View? = this
    while (current != null) {
        (current as? DialogWindowProvider)?.let { return it.window }
        current = current.parent as? View
    }
    return null
}

private fun View.activityWindow(): Window? {
    var current: Context? = context
    while (current is ContextWrapper) {
        if (current is Activity) return current.window
        current = current.baseContext
    }
    return null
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
            PinButton(current = current, onClick = { callbacks.onTogglePin(current) })
            IconButton(onClick = { callbacks.onOpenOriginal(current) }) {
                Icon(
                    Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = stringResource(R.string.library_action_open_original),
                    tint = Color.White,
                )
            }
        }
    }
}

/** Compact pin action that does not dominate the viewer toolbar. */
@Composable
private fun PinButton(
    current: DownloadedMedia,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(PIN_BUTTON_SIZE),
    ) {
        Icon(
            Icons.Rounded.PushPin,
            contentDescription =
                stringResource(
                    if (current.pinned) R.string.library_action_unpin else R.string.library_action_pin,
                ),
            tint =
                if (current.pinned) {
                    MaterialTheme.colorScheme.primary
                } else {
                    Color.White.copy(alpha = 0.75f)
                },
            modifier = Modifier.size(PIN_ICON_SIZE),
        )
    }
}

@Composable
private fun MediaPage(
    media: DownloadedMedia,
    chromeVisible: Boolean,
    onToggleChrome: () -> Unit,
    onInteraction: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when (media.mediaType) {
            MediaType.PHOTO ->
                AsyncImage(
                    model = File(media.filePath),
                    contentDescription = media.title,
                    contentScale = ContentScale.Fit,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures { onToggleChrome() }
                            },
                )
            MediaType.AUDIO -> AudioPage(media = media, onToggleChrome = onToggleChrome)
            MediaType.VIDEO ->
                VideoPlayer(
                    media = media,
                    chromeVisible = chromeVisible,
                    onToggleChrome = onToggleChrome,
                    onInteraction = onInteraction,
                )
            MediaType.ANIMATION -> AnimationPlayer(media = media, onToggleChrome = onToggleChrome)
        }
    }
}

@Composable
private fun VideoPlayer(
    media: DownloadedMedia,
    chromeVisible: Boolean,
    onToggleChrome: () -> Unit,
    onInteraction: () -> Unit,
) {
    val context = LocalContext.current
    val player = rememberPlayer(context = context, media = media)
    var isPlaying by remember(player) { mutableStateOf(player.isPlaying) }
    var positionMs by remember(player) { mutableLongStateOf(0L) }
    var durationMs by remember(player) { mutableLongStateOf(0L) }
    var captionTracks by remember(player) { mutableStateOf(emptyList<CaptionTrack>()) }
    var captionsEnabled by remember(player) { mutableStateOf(false) }
    var captionsMenuOpen by remember(player) { mutableStateOf(false) }
    var scrubbing by remember(player) { mutableStateOf(false) }
    var scrubPositionMs by remember(player) { mutableLongStateOf(0L) }
    var volumeOverlay by remember(player) { mutableStateOf<Float?>(null) }
    var seekOverlay by remember(player) { mutableStateOf<SeekPreview?>(null) }
    var muted by remember(player) { mutableStateOf(false) }

    DisposableEffect(player) {
        val listener =
            object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    durationMs = player.playableDuration()
                }

                override fun onTracksChanged(tracks: Tracks) {
                    captionTracks = tracks.captionTracks()
                }

                override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) {
                    captionsEnabled = !parameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
                }
            }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(player) {
        while (true) {
            durationMs = player.playableDuration()
            if (!scrubbing) positionMs = player.currentPosition.coerceAtLeast(0)
            delay(PROGRESS_INTERVAL_MS)
        }
    }

    fun selectCaption(track: CaptionTrack?) {
        val builder =
            player.trackSelectionParameters
                .buildUpon()
                .setSelectTextByDefault(track != null)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, track == null)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (track != null) {
            builder.addOverride(TrackSelectionOverride(track.group, track.index))
        }
        player.trackSelectionParameters = builder.build()
        captionsEnabled = track != null
        onInteraction()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        PlayerSurface(player = player, useController = false)
        PlayerGestures(
            player = player,
            durationMs = durationMs,
            onToggleChrome = onToggleChrome,
            onInteraction = onInteraction,
            onSeekPreview = { seekOverlay = it },
            onSeekFinished = { target ->
                player.seekTo(target)
                positionMs = target
            },
            onVolumePreview = { volume ->
                volumeOverlay = volume
                if (volume != null && volume > 0f && muted) {
                    muted = false
                    player.volume = 1f
                }
            },
        )
        AnimatedVisibility(
            visible = chromeVisible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn() + slideInVertically(initialOffsetY = { it }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { it }),
        ) {
            PlayerControls(
                isPlaying = isPlaying,
                muted = muted,
                positionMs = if (scrubbing) scrubPositionMs else positionMs,
                durationMs = durationMs,
                captionTracks = captionTracks,
                captionsEnabled = captionsEnabled,
                captionsMenuOpen = captionsMenuOpen,
                onTogglePlay = {
                    if (player.isPlaying) player.pause() else player.play()
                    onInteraction()
                },
                onToggleMute = {
                    muted = !muted
                    player.volume = if (muted) 0f else 1f
                    onInteraction()
                },
                onScrub = { value ->
                    scrubbing = true
                    scrubPositionMs = value
                    onInteraction()
                },
                onScrubFinished = {
                    player.seekTo(scrubPositionMs)
                    positionMs = scrubPositionMs
                    scrubbing = false
                    onInteraction()
                },
                onToggleCaptions = {
                    selectCaption(if (captionsEnabled) null else captionTracks.firstOrNull())
                },
                onCaptionsMenuChange = { open ->
                    captionsMenuOpen = open
                    onInteraction()
                },
                onSelectCaption = { track ->
                    selectCaption(track)
                    captionsMenuOpen = false
                },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding(),
            )
        }
        VolumeOverlay(volume = volumeOverlay)
        SeekIndicator(preview = seekOverlay)
    }
}

@Composable
private fun PlayerSurface(
    player: ExoPlayer,
    useController: Boolean,
) {
    AndroidView(
        factory = { viewContext ->
            PlayerView(viewContext).apply {
                this.player = player
                this.useController = useController
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                subtitleView?.setStyle(
                    CaptionStyleCompat(
                        AndroidColor.WHITE,
                        AndroidColor.TRANSPARENT,
                        AndroidColor.TRANSPARENT,
                        CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                        AndroidColor.BLACK,
                        null,
                    ),
                )
                subtitleView?.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, SUBTITLE_TEXT_SIZE_SP)
            }
        },
        update = { view -> view.player = player },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun PlayerGestures(
    player: ExoPlayer,
    durationMs: Long,
    onToggleChrome: () -> Unit,
    onInteraction: () -> Unit,
    onSeekPreview: (SeekPreview?) -> Unit,
    onSeekFinished: (Long) -> Unit,
    onVolumePreview: (Float?) -> Unit,
) {
    val context = LocalContext.current
    val latestToggle by rememberUpdatedState(onToggleChrome)
    val latestInteraction by rememberUpdatedState(onInteraction)
    val latestSeekPreview by rememberUpdatedState(onSeekPreview)
    val latestSeekFinished by rememberUpdatedState(onSeekFinished)
    val latestVolumePreview by rememberUpdatedState(onVolumePreview)
    val latestDuration by rememberUpdatedState(durationMs)

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .pointerInput(player) {
                    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var total = Offset.Zero
                        var mode: GestureMode? = null
                        var startPosition = 0L
                        var startVolume = 0
                        var maxVolume = 1
                        var targetPosition = 0L
                        var pressed = true
                        while (pressed) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            total += change.positionChange()
                            if (mode == null && total.getDistance() > viewConfiguration.touchSlop) {
                                mode = if (abs(total.x) >= abs(total.y)) GestureMode.SEEK else GestureMode.VOLUME
                                latestInteraction()
                                when (mode) {
                                    GestureMode.SEEK -> {
                                        startPosition = player.currentPosition.coerceAtLeast(0)
                                        targetPosition = startPosition
                                    }
                                    GestureMode.VOLUME -> {
                                        startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                        maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                    }
                                }
                            }
                            when (mode) {
                                GestureMode.SEEK -> {
                                    val width = size.width.coerceAtLeast(1)
                                    val jump = (total.x / width * SEEK_RANGE_MS).roundToLong()
                                    targetPosition =
                                        (startPosition + jump).coerceIn(0L, latestDuration.coerceAtLeast(0L))
                                    latestSeekPreview(SeekPreview(targetPosition, jump))
                                    change.consume()
                                }
                                GestureMode.VOLUME -> {
                                    val height = size.height.coerceAtLeast(1)
                                    val fraction =
                                        (
                                            startVolume.toFloat() / maxVolume.toFloat() -
                                                total.y / height
                                        ).coerceIn(0f, 1f)
                                    val level = (fraction * maxVolume).roundToInt()
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0)
                                    latestVolumePreview(if (maxVolume == 0) 0f else level.toFloat() / maxVolume)
                                    change.consume()
                                }
                                null -> Unit
                            }
                            pressed = change.pressed
                        }
                        if (mode == null) {
                            latestToggle()
                        } else {
                            if (mode == GestureMode.SEEK) latestSeekFinished(targetPosition)
                            latestSeekPreview(null)
                            latestVolumePreview(null)
                            latestInteraction()
                        }
                    }
                },
    )
}

@Composable
private fun PlayerControls(
    isPlaying: Boolean,
    muted: Boolean,
    positionMs: Long,
    durationMs: Long,
    captionTracks: List<CaptionTrack>,
    captionsEnabled: Boolean,
    captionsMenuOpen: Boolean,
    onTogglePlay: () -> Unit,
    onToggleMute: () -> Unit,
    onScrub: (Long) -> Unit,
    onScrubFinished: () -> Unit,
    onToggleCaptions: () -> Unit,
    onCaptionsMenuChange: (Boolean) -> Unit,
    onSelectCaption: (CaptionTrack?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = formatDuration(positionMs),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
            )
            Slider(
                value = positionMs.coerceIn(0L, durationMs.coerceAtLeast(1L)).toFloat(),
                onValueChange = { onScrub(it.toLong()) },
                onValueChangeFinished = onScrubFinished,
                valueRange = 0f..durationMs.coerceAtLeast(1L).toFloat(),
                colors =
                    SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                    ),
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
            )
            Text(
                text = formatDuration(durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.7f),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onTogglePlay) {
                Icon(
                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription =
                        stringResource(
                            if (isPlaying) R.string.library_viewer_pause else R.string.library_viewer_play,
                        ),
                    tint = Color.White,
                )
            }
            IconButton(onClick = onToggleMute) {
                Icon(
                    if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription =
                        stringResource(
                            if (muted) R.string.library_viewer_unmute else R.string.library_viewer_mute,
                        ),
                    tint = if (muted) MaterialTheme.colorScheme.primary else Color.White,
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            if (captionTracks.isNotEmpty()) {
                IconButton(onClick = onToggleCaptions) {
                    Icon(
                        if (captionsEnabled) Icons.Rounded.Subtitles else Icons.Rounded.SubtitlesOff,
                        contentDescription =
                            stringResource(
                                if (captionsEnabled) {
                                    R.string.library_viewer_captions_off
                                } else {
                                    R.string.library_viewer_captions_on
                                },
                            ),
                        tint = if (captionsEnabled) MaterialTheme.colorScheme.primary else Color.White,
                    )
                }
                Box {
                    IconButton(onClick = { onCaptionsMenuChange(true) }) {
                        Icon(
                            Icons.Rounded.Language,
                            contentDescription = stringResource(R.string.library_viewer_caption_language),
                            tint = Color.White,
                        )
                    }
                    DropdownMenu(
                        expanded = captionsMenuOpen,
                        onDismissRequest = { onCaptionsMenuChange(false) },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.library_viewer_caption_off)) },
                            onClick = { onSelectCaption(null) },
                        )
                        captionTracks.forEach { track ->
                            DropdownMenuItem(
                                text = { Text(track.label) },
                                onClick = { onSelectCaption(track) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VolumeOverlay(volume: Float?) {
    if (volume == null) return
    Box(modifier = Modifier.fillMaxSize().padding(end = 24.dp), contentAlignment = Alignment.CenterEnd) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.Black.copy(alpha = 0.7f),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    if (volume <= 0f) {
                        Icons.AutoMirrored.Rounded.VolumeOff
                    } else {
                        Icons.AutoMirrored.Rounded.VolumeUp
                    },
                    contentDescription = null,
                    tint = Color.White,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier =
                        Modifier
                            .width(6.dp)
                            .height(140.dp)
                            .background(Color.White.copy(alpha = 0.25f), RoundedCornerShape(3.dp)),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .fillMaxHeight(volume.coerceIn(0f, 1f))
                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp)),
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "${(volume.coerceIn(0f, 1f) * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun SeekIndicator(preview: SeekPreview?) {
    if (preview == null) return
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.Black.copy(alpha = 0.7f),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (preview.deltaMs >= 0) {
                        Icons.Rounded.FastForward
                    } else {
                        Icons.Rounded.FastRewind
                    },
                    contentDescription = null,
                    tint = Color.White,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = formatDuration(preview.targetMs),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                )
                if (preview.deltaMs != 0L) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text =
                            (if (preview.deltaMs > 0) "+" else "-") +
                                formatDuration(abs(preview.deltaMs)),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.7f),
                    )
                }
            }
        }
    }
}

@Composable
private fun AnimationPlayer(
    media: DownloadedMedia,
    onToggleChrome: () -> Unit,
) {
    val context = LocalContext.current
    val player = rememberPlayer(context = context, media = media)
    Box(modifier = Modifier.fillMaxSize()) {
        PlayerSurface(player = player, useController = false)
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures { onToggleChrome() }
                    },
        )
    }
}

@Composable
private fun AudioPage(
    media: DownloadedMedia,
    onToggleChrome: () -> Unit,
) {
    val context = LocalContext.current
    val player = rememberPlayer(context = context, media = media)
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { onToggleChrome() }
                }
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
            PlayerSurface(player = player, useController = true)
        }
    }
}

@Composable
private fun rememberPlayer(
    context: Context,
    media: DownloadedMedia,
): ExoPlayer {
    val player =
        remember(media.filePath) {
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(media.exoMediaItem())
                repeatMode =
                    if (media.mediaType == MediaType.ANIMATION) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                volume = if (media.mediaType == MediaType.ANIMATION) 0f else 1f
                trackSelectionParameters =
                    trackSelectionParameters
                        .buildUpon()
                        .setSelectTextByDefault(false)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                playWhenReady = true
                prepare()
            }
        }
    DisposableEffect(player) { onDispose { player.release() } }
    return player
}

private fun DownloadedMedia.exoMediaItem(): ExoMediaItem {
    val builder = ExoMediaItem.Builder().setUri(Uri.fromFile(File(filePath)))
    val subtitles = subtitlesFor(filePath)
    if (subtitles.isNotEmpty()) {
        builder.setSubtitleConfigurations(
            subtitles.map { subtitle ->
                ExoMediaItem.SubtitleConfiguration
                    .Builder(Uri.fromFile(subtitle.file))
                    .setMimeType(subtitle.mimeType)
                    .setLanguage(subtitle.language)
                    .setLabel(subtitle.label)
                    .build()
            },
        )
    }
    return builder.build()
}

private fun ExoPlayer.playableDuration(): Long = duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L

private fun Tracks.captionTracks(): List<CaptionTrack> =
    groups
        .filter { it.type == C.TRACK_TYPE_TEXT && it.isSupported }
        .flatMap { group ->
            (0 until group.length).map { index ->
                CaptionTrack(
                    group = group.mediaTrackGroup,
                    index = index,
                    label = captionLabel(group.getTrackFormat(index), index),
                )
            }
        }

private fun captionLabel(
    format: Format,
    index: Int,
): String {
    format.label?.takeIf { it.isNotBlank() }?.let { return it }
    val language = format.language?.takeIf { it.isNotBlank() }
    if (language != null) {
        val name =
            runCatching { Locale.forLanguageTag(language).getDisplayLanguage(Locale.getDefault()) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() && !it.equals("und", ignoreCase = true) }
        if (name != null) return name
    }
    return "Subtitles ${index + 1}"
}

private data class CaptionTrack(
    val group: TrackGroup,
    val index: Int,
    val label: String,
)

private data class SeekPreview(
    val targetMs: Long,
    val deltaMs: Long,
)

private enum class GestureMode {
    SEEK,
    VOLUME,
}

private const val CHROME_TIMEOUT_MS = 3_000L
private const val PROGRESS_INTERVAL_MS = 400L
private const val SEEK_RANGE_MS = 120_000L
private const val SUBTITLE_TEXT_SIZE_SP = 18f
private val PIN_BUTTON_SIZE = 32.dp
private val PIN_ICON_SIZE = 18.dp
