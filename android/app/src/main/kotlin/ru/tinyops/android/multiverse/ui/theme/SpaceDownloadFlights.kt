package ru.tinyops.android.multiverse.ui.theme

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import ru.tinyops.android.multiverse.R
import ru.tinyops.android.multiverse.core.domain.DownloadJob
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private const val FRAME_INTERVAL_MILLIS = 34L
private const val RADIANS_TO_DEGREES = 180.0 / PI
private val ShipSprites =
    intArrayOf(
        R.drawable.space_ship_iskra,
        R.drawable.space_ship_gran,
        R.drawable.space_ship_orbita,
        R.drawable.space_ship_mayak,
        R.drawable.space_ship_prisma,
        R.drawable.space_ship_skat,
        R.drawable.space_ship_bliznetsy,
        R.drawable.space_ship_kometa,
        R.drawable.space_ship_atlas,
        R.drawable.space_ship_parus,
    )

private val DeckSaver =
    listSaver(
        save = { deck: SpaceShipDeck -> listOf(deck.usedMask, deck.lastShip) },
        restore = { SpaceShipDeck(usedMask = it[0], lastShip = it[1]) },
    )

@Composable
internal fun rememberSpaceFlightScene(): SpaceFlightScene {
    val deck = rememberSaveable(saver = DeckSaver) { SpaceShipDeck() }
    return remember(deck) { SpaceFlightScene(deck) }
}

@Composable
internal fun SpaceDownloadFlights(
    jobs: List<DownloadJob>,
    scene: SpaceFlightScene,
) {
    if (rememberFlightMotionEnabled()) {
        VisibleDownloadFlights(jobs, scene)
    }
}

@Composable
private fun VisibleDownloadFlights(
    jobs: List<DownloadJob>,
    scene: SpaceFlightScene,
) {
    var flights by remember(scene) { mutableStateOf(emptyList<SpaceFlight>()) }
    val latestJobs by rememberUpdatedState(jobs)
    DisposableEffect(scene) {
        onDispose { scene.pause() }
    }
    LaunchedEffect(jobs, scene) {
        flights = scene.update(jobs, SystemClock.uptimeMillis())
    }

    val drawnFlights = flights
    if (drawnFlights.isEmpty()) return
    val sprites =
        drawnFlights.map { flight ->
            key(flight.jobId) { ImageBitmap.imageResource(ShipSprites[flight.ship]) }
        }
    var frameTime by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    LaunchedEffect(drawnFlights, scene) {
        val nextExit = drawnFlights.filter { it.exiting }.minOfOrNull { it.motion.end }
        val until = nextExit ?: drawnFlights.maxOf { it.motion.end }
        while (frameTime < until) {
            val nextFrame = frameTime + FRAME_INTERVAL_MILLIS
            delay((nextFrame - SystemClock.uptimeMillis()).coerceAtLeast(0L))
            frameTime = SystemClock.uptimeMillis()
        }
        if (nextExit != null) flights = scene.update(latestJobs, frameTime)
    }

    Canvas(Modifier.fillMaxSize().clipToBounds()) {
        val now = frameTime
        for (index in drawnFlights.indices) {
            val flight = drawnFlights[index]
            if (!flight.exiting || now < flight.motion.end) {
                drawShip(sprites[index], flight, flight.motion.position(now))
            }
        }
    }
}

@Composable
private fun rememberFlightMotionEnabled(): Boolean {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(false) }
    LifecycleResumeEffect(context) {
        val power = context.getSystemService(PowerManager::class.java)
        val resolver = context.contentResolver
        var resumed = true

        fun refresh() {
            enabled =
                resumed && power?.isPowerSaveMode == false &&
                Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }

        val batterySaver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) = refresh()
            }
        val motionPreference =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = refresh()
            }

        ContextCompat.registerReceiver(
            context,
            batterySaver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            motionPreference,
        )
        refresh()
        onPauseOrDispose {
            resumed = false
            enabled = false
            context.unregisterReceiver(batterySaver)
            resolver.unregisterContentObserver(motionPreference)
        }
    }
    return enabled
}

private fun DrawScope.drawShip(
    sprite: ImageBitmap,
    flight: SpaceFlight,
    progress: Float,
) {
    val track = flight.track
    val direction = if (flight.mirrored) -1f else 1f
    val distance = .43f * progress + .57f * progress * progress * progress
    val curve = PI.toFloat() * distance
    val dx = track.endX - track.startX
    val dy = track.endY - track.startY
    val x = track.startX + dx * distance
    val y = track.startY + dy * distance + track.bend * sin(curve)
    val headingX = dx * size.width * direction
    val headingY = (dy + track.bend * PI.toFloat() * cos(curve)) * size.height
    val left = headingX < 0f
    val heading = (atan2(headingY, headingX) * RADIANS_TO_DEGREES).toFloat()
    val bank = sin(progress * PI.toFloat() * 1.6f)
    val rotation = heading + if (left) 150f - 5f * bank else 30f + 5f * bank

    val approach = progress.pow(2.45f) * (1f - .28f * progress * progress)
    val zoom = size.minDimension / 315f * (.082f + 1.02f * approach)
    val width = (212f * zoom).roundToInt().coerceAtLeast(1)
    val height = (width.toFloat() * sprite.height / sprite.width).roundToInt().coerceAtLeast(1)
    val alpha = (.36f + progress * 1.65f).coerceAtMost(.85f)

    val screenX = if (flight.mirrored) 1f - x else x
    withTransform({
        translate(left = size.width * screenX, top = size.height * y)
        rotate(rotation, pivot = Offset.Zero)
        scale(if (left) -1f else 1f, 1f - .10f * bank, pivot = Offset.Zero)
    }) {
        drawImage(
            image = sprite,
            dstOffset = IntOffset(-width / 2, -height / 2),
            dstSize = IntSize(width, height),
            alpha = alpha,
            filterQuality = FilterQuality.Low,
        )
    }
}
