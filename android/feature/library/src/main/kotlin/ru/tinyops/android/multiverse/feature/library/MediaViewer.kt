@file:androidx.media3.common.util.UnstableApi

package ru.tinyops.android.multiverse.feature.library

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.util.TypedValue
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import kotlinx.coroutines.launch
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.MediaType
import java.io.File
import java.util.Locale
import kotlin.math.abs
import android.graphics.Color as AndroidColor
import androidx.media3.common.MediaItem as ExoMediaItem

/** Full-screen Media3 viewer for videos, audio, animations, photos, and albums. */
@Composable
fun MediaViewer(
    items: List<DownloadedMedia>,
    initialIndex: Int,
    resumeThresholdMs: Long,
    playbackPositions: PlaybackPositionRecorder,
    callbacks: LibraryCallbacks,
    onDismiss: () -> Unit,
) {
    if (items.isEmpty()) return
    val pagerState = rememberPagerState(initialPage = initialIndex.coerceIn(items.indices), pageCount = { items.size })
    val current = items[pagerState.currentPage.coerceIn(items.indices)]
    val captionControls = remember { CaptionControls() }
    var fullscreen by remember { mutableStateOf(false) }
    val dragOffset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val windowHeight = LocalWindowInfo.current.containerSize.height.toFloat()
    val swipeThreshold = windowHeight * SWIPE_THRESHOLD_FRACTION
    val settleSpec =
        spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
    val exitSpec = tween<Float>(durationMillis = DRAG_EXIT_MS)

    var chromeVisible by remember { mutableStateOf(true) }
    var interactionAt by remember { mutableLongStateOf(0L) }
    var captionsMenuOpen by remember { mutableStateOf(false) }
    val showChrome = {
        chromeVisible = true
        interactionAt = System.currentTimeMillis()
    }
    val toggleChrome = {
        if (chromeVisible) chromeVisible = false else showChrome()
    }

    LaunchedEffect(chromeVisible, interactionAt, captionsMenuOpen) {
        if (chromeVisible && !captionsMenuOpen) {
            delay(CHROME_TIMEOUT_MS)
            chromeVisible = false
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        captionsMenuOpen = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val view = LocalView.current
        DisposableEffect(view) {
            val previous = view.keepScreenOn
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = previous }
        }
        ImmersiveMode(enabled = fullscreen)
        ViewerOrientation(fullscreen = fullscreen)
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { translationY = dragOffset.value },
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    pageSpacing = 0.dp,
                ) { page ->
                    MediaPage(
                        media = items[page],
                        active = page == pagerState.currentPage,
                        chromeVisible = chromeVisible,
                        captionControls = captionControls,
                        resumeThresholdMs = resumeThresholdMs,
                        playbackPositions = playbackPositions,
                        onToggleChrome = toggleChrome,
                        onInteraction = showChrome,
                        onVerticalDrag = { drag ->
                            val resisted =
                                if (fullscreen && drag < 0f) drag * FULLSCREEN_PULL_RESISTANCE else drag
                            scope.launch { dragOffset.snapTo(resisted) }
                        },
                        onVerticalDragEnd = { drag ->
                            when {
                                !fullscreen && drag <= -swipeThreshold -> {
                                    fullscreen = true
                                    showChrome()
                                    scope.launch { dragOffset.animateTo(0f, settleSpec) }
                                }
                                fullscreen && drag >= swipeThreshold -> {
                                    fullscreen = false
                                    showChrome()
                                    scope.launch { dragOffset.animateTo(0f, settleSpec) }
                                }
                                !fullscreen && drag >= swipeThreshold -> {
                                    scope.launch {
                                        dragOffset.animateTo(windowHeight, exitSpec)
                                        onDismiss()
                                    }
                                }
                                else -> scope.launch { dragOffset.animateTo(0f, settleSpec) }
                            }
                        },
                    )
                }
                AnimatedVisibility(
                    visible = chromeVisible,
                    modifier = Modifier.align(Alignment.TopCenter),
                    enter = fadeIn() + slideInVertically(initialOffsetY = { -it }),
                    exit = fadeOut() + slideOutVertically(targetOffsetY = { -it }),
                ) {
                    ViewerTopBar(
                        current = current,
                        position = if (items.size > 1) "${pagerState.currentPage + 1} / ${items.size}" else null,
                        captionControls = captionControls,
                        captionsMenuOpen = captionsMenuOpen,
                        onCaptionsMenuChange = { captionsMenuOpen = it },
                        onDismiss = onDismiss,
                        callbacks = callbacks,
                    )
                }
            }
        }
    }
}

/** Hides the system bars while the viewer is open and restores them on exit. */
@Composable
private fun ImmersiveMode(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        val controller = ViewCompat.getWindowInsetsController(view)
        if (enabled) {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (enabled) controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

/** Plays full-screen in landscape and returns to portrait in the normal viewer. */
@Composable
private fun ViewerOrientation(fullscreen: Boolean) {
    val activity = LocalContext.current.findActivity() ?: return
    DisposableEffect(activity) {
        val previous = activity.requestedOrientation
        onDispose { activity.requestedOrientation = previous }
    }
    LaunchedEffect(activity, fullscreen) {
        activity.requestedOrientation =
            if (fullscreen) {
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
    }
}

private fun Context.findActivity(): Activity? {
    var context: Context? = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}

@Composable
private fun ViewerTopBar(
    current: DownloadedMedia,
    position: String?,
    captionControls: CaptionControls,
    captionsMenuOpen: Boolean,
    onCaptionsMenuChange: (Boolean) -> Unit,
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
                    .padding(start = 4.dp, end = 4.dp, top = CHROME_EDGE_PADDING, bottom = 4.dp),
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
                    text = listOfNotNull(formatBytes(current.sizeBytes), position).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.7f),
                )
            }
            if (current.mediaType == MediaType.VIDEO) {
                val captionsAvailable =
                    captionControls.mediaId == current.id &&
                        captionControls.tracks.isNotEmpty()
                SubtitlesButton(
                    available = captionsAvailable,
                    captionControls = captionControls,
                    menuOpen = captionsMenuOpen,
                    onMenuOpenChange = onCaptionsMenuChange,
                )
            } else if (current.mediaType != MediaType.PHOTO) {
                PinButton(current = current, onClick = { callbacks.onTogglePin(current) })
            }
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

/** Subtitle button for videos that opens the track list; disabled while the video has no text tracks. */
@Composable
private fun SubtitlesButton(
    available: Boolean,
    captionControls: CaptionControls,
    menuOpen: Boolean,
    onMenuOpenChange: (Boolean) -> Unit,
) {
    val enabled = available && captionControls.enabled
    Box {
        IconButton(onClick = { onMenuOpenChange(!menuOpen) }, enabled = available) {
            Icon(
                if (enabled) Icons.Rounded.Subtitles else Icons.Rounded.SubtitlesOff,
                contentDescription =
                    stringResource(
                        when {
                            !available -> R.string.library_viewer_captions_unavailable
                            enabled -> R.string.library_viewer_captions_off
                            else -> R.string.library_viewer_captions_on
                        },
                    ),
                tint =
                    when {
                        !available -> Color.White.copy(alpha = 0.38f)
                        enabled -> MaterialTheme.colorScheme.primary
                        else -> Color.White
                    },
            )
        }
        DropdownMenu(
            expanded = menuOpen && available,
            onDismissRequest = { onMenuOpenChange(false) },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.library_viewer_caption_off)) },
                onClick = {
                    captionControls.select?.invoke(null)
                    onMenuOpenChange(false)
                },
            )
            captionControls.tracks.forEach { track ->
                DropdownMenuItem(
                    text = { Text(track.label) },
                    onClick = {
                        captionControls.select?.invoke(track)
                        onMenuOpenChange(false)
                    },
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
    active: Boolean,
    chromeVisible: Boolean,
    captionControls: CaptionControls,
    resumeThresholdMs: Long,
    playbackPositions: PlaybackPositionRecorder,
    onToggleChrome: () -> Unit,
    onInteraction: () -> Unit,
    onVerticalDrag: (Float) -> Unit,
    onVerticalDragEnd: (Float) -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when (media.mediaType) {
            MediaType.PHOTO ->
                PhotoPage(
                    media = media,
                    onToggleChrome = onToggleChrome,
                    onVerticalDrag = onVerticalDrag,
                    onVerticalDragEnd = onVerticalDragEnd,
                )
            MediaType.AUDIO -> AudioPage(media = media, active = active, onToggleChrome = onToggleChrome)
            MediaType.VIDEO ->
                VideoPlayer(
                    media = media,
                    active = active,
                    chromeVisible = chromeVisible,
                    captionControls = captionControls,
                    resumeThresholdMs = resumeThresholdMs,
                    playbackPositions = playbackPositions,
                    onToggleChrome = onToggleChrome,
                    onInteraction = onInteraction,
                    onVerticalDrag = onVerticalDrag,
                    onVerticalDragEnd = onVerticalDragEnd,
                )
            MediaType.ANIMATION -> AnimationPlayer(media = media, active = active, onToggleChrome = onToggleChrome)
        }
    }
}

@Composable
private fun VideoPlayer(
    media: DownloadedMedia,
    active: Boolean,
    chromeVisible: Boolean,
    captionControls: CaptionControls,
    resumeThresholdMs: Long,
    playbackPositions: PlaybackPositionRecorder,
    onToggleChrome: () -> Unit,
    onInteraction: () -> Unit,
    onVerticalDrag: (Float) -> Unit,
    onVerticalDragEnd: (Float) -> Unit,
) {
    val context = LocalContext.current
    val resumeEnabled =
        remember(media.id, media.durationMs, resumeThresholdMs) {
            media.durationMs <= 0 || media.durationMs >= resumeThresholdMs
        }
    val player =
        rememberPlayer(
            context = context,
            media = media,
            active = active,
            onPersistPosition = { position, duration ->
                playbackPositions.record(media.id, position, duration, resumeThresholdMs)
            },
        )
    var isPlaying by remember(player) { mutableStateOf(player.isPlaying) }
    var positionMs by remember(player) { mutableLongStateOf(0L) }
    var durationMs by remember(player) { mutableLongStateOf(0L) }
    var captionTracks by remember(player) { mutableStateOf(emptyList<CaptionTrack>()) }
    var captionsEnabled by remember(player) { mutableStateOf(false) }
    var scrubbing by remember(player) { mutableStateOf(false) }
    var scrubPositionMs by remember(player) { mutableLongStateOf(0L) }
    var muted by remember(player) { mutableStateOf(false) }

    DisposableEffect(player) {
        val listener =
            object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                    if (!playing) {
                        playbackPositions.record(
                            media.id,
                            player.currentPosition,
                            player.playableDuration(),
                            resumeThresholdMs,
                        )
                    }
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

    LaunchedEffect(player, media.id, resumeEnabled) {
        if (!resumeEnabled) return@LaunchedEffect
        val saved = playbackPositions.position(media.id) ?: return@LaunchedEffect
        val duration = media.durationMs.takeIf { it > 0 } ?: player.playableDuration()
        if (saved <= 0 || (duration > 0 && saved >= duration - PLAYBACK_COMPLETION_TAIL_MS)) {
            playbackPositions.clear(media.id)
            return@LaunchedEffect
        }
        player.seekTo(saved)
        positionMs = saved
    }

    LaunchedEffect(player, media.id, resumeEnabled, resumeThresholdMs) {
        if (!resumeEnabled) return@LaunchedEffect
        var lastPersistedAt = 0L
        while (true) {
            val duration = player.playableDuration()
            if (player.isPlaying && duration >= resumeThresholdMs) {
                val now = System.currentTimeMillis()
                if (now - lastPersistedAt >= RESUME_PERSIST_INTERVAL_MS) {
                    playbackPositions.record(media.id, player.currentPosition, duration, resumeThresholdMs)
                    lastPersistedAt = now
                }
            }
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

    SideEffect {
        if (active) {
            captionControls.mediaId = media.id
            captionControls.tracks = captionTracks
            captionControls.enabled = captionsEnabled
            captionControls.select = { track -> selectCaption(track) }
        }
    }

    DisposableEffect(player, active) {
        onDispose {
            if (active && captionControls.mediaId == media.id) {
                captionControls.mediaId = null
                captionControls.tracks = emptyList()
                captionControls.select = null
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        PlayerSurface(player = player, useController = false)
        ViewerGestures(
            onToggleChrome = onToggleChrome,
            onVerticalDrag = onVerticalDrag,
            onVerticalDragEnd = onVerticalDragEnd,
        )
        AnimatedVisibility(
            visible = chromeVisible,
            modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            CenterPlayButton(
                isPlaying = isPlaying,
                onClick = {
                    if (player.isPlaying) player.pause() else player.play()
                    onInteraction()
                },
            )
        }
        AnimatedVisibility(
            visible = chromeVisible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn() + slideInVertically(initialOffsetY = { it }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { it }),
        ) {
            PlayerControls(
                muted = muted,
                positionMs = if (scrubbing) scrubPositionMs else positionMs,
                durationMs = durationMs,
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
                modifier =
                    Modifier
                        .fillMaxWidth(),
            )
        }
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
private fun CenterPlayButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.55f),
        modifier = Modifier.size(PLAY_BUTTON_SIZE),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription =
                    stringResource(
                        if (isPlaying) R.string.library_viewer_pause else R.string.library_viewer_play,
                    ),
                tint = Color.White,
                modifier = Modifier.size(PLAY_ICON_SIZE),
            )
        }
    }
}

@Composable
private fun ViewerGestures(
    onToggleChrome: () -> Unit,
    onVerticalDrag: (Float) -> Unit,
    onVerticalDragEnd: (Float) -> Unit,
) {
    val latestToggle by rememberUpdatedState(onToggleChrome)
    val latestVerticalDrag by rememberUpdatedState(onVerticalDrag)
    val latestVerticalDragEnd by rememberUpdatedState(onVerticalDragEnd)

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { latestToggle() })
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var total = Offset.Zero
                        var vertical: Boolean? = null
                        var pressed = true
                        while (pressed) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            total += change.positionChange()
                            if (vertical == null && total.getDistance() > viewConfiguration.touchSlop) {
                                vertical = abs(total.y) >= abs(total.x)
                            }
                            if (vertical == true) {
                                latestVerticalDrag(total.y)
                                change.consume()
                            }
                            pressed = change.pressed
                        }
                        if (vertical == true) latestVerticalDragEnd(total.y)
                    }
                },
    )
}

@Composable
private fun PlayerControls(
    muted: Boolean,
    positionMs: Long,
    durationMs: Long,
    onToggleMute: () -> Unit,
    onScrub: (Long) -> Unit,
    onScrubFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .background(Color.Black.copy(alpha = 0.55f))
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = CHROME_EDGE_PADDING),
        verticalArrangement = Arrangement.spacedBy(4.dp),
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
        }
    }
}

@Composable
private fun PhotoPage(
    media: DownloadedMedia,
    onToggleChrome: () -> Unit,
    onVerticalDrag: (Float) -> Unit,
    onVerticalDragEnd: (Float) -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AsyncImage(
            model = File(media.filePath),
            contentDescription = media.title,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        ViewerGestures(
            onToggleChrome = onToggleChrome,
            onVerticalDrag = onVerticalDrag,
            onVerticalDragEnd = onVerticalDragEnd,
        )
    }
}

@Composable
private fun AnimationPlayer(
    media: DownloadedMedia,
    active: Boolean,
    onToggleChrome: () -> Unit,
) {
    val context = LocalContext.current
    val player = rememberPlayer(context = context, media = media, active = active)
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
    active: Boolean,
    onToggleChrome: () -> Unit,
) {
    val context = LocalContext.current
    val player = rememberPlayer(context = context, media = media, active = active)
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
    active: Boolean,
    onPersistPosition: (positionMs: Long, durationMs: Long) -> Unit = { _, _ -> },
): ExoPlayer {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentActive by rememberUpdatedState(active)
    val persistPosition by rememberUpdatedState(onPersistPosition)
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
                playWhenReady = active
                prepare()
            }
        }
    LaunchedEffect(player, active) {
        player.playWhenReady = active
    }
    DisposableEffect(player, lifecycleOwner) {
        var resumeOnStart = false
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                        if (player.playWhenReady) {
                            resumeOnStart = true
                            player.playWhenReady = false
                        }
                    }
                    Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> {
                        if (resumeOnStart && currentActive) {
                            resumeOnStart = false
                            player.playWhenReady = true
                        }
                    }
                    else -> Unit
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(player) {
        onDispose {
            persistPosition(player.currentPosition, player.playableDuration())
            player.release()
        }
    }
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

private class CaptionControls {
    var mediaId by mutableStateOf<String?>(null)
    var tracks by mutableStateOf(emptyList<CaptionTrack>())
    var enabled by mutableStateOf(false)
    var select: ((CaptionTrack?) -> Unit)? = null
}

private const val CHROME_TIMEOUT_MS = 3_000L
private const val PROGRESS_INTERVAL_MS = 400L
private const val RESUME_PERSIST_INTERVAL_MS = 5_000L
private const val SUBTITLE_TEXT_SIZE_SP = 18f
private const val SWIPE_THRESHOLD_FRACTION = 0.1f
private const val FULLSCREEN_PULL_RESISTANCE = 0.2f
private const val DRAG_EXIT_MS = 220
private val CHROME_EDGE_PADDING = 10.dp
private val PIN_BUTTON_SIZE = 32.dp
private val PIN_ICON_SIZE = 18.dp
private val PLAY_BUTTON_SIZE = 72.dp
private val PLAY_ICON_SIZE = 40.dp
