package ru.tinyops.android.multiverse.ui.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.tinyops.android.multiverse.R
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private val Cobalt = Color(0xFF314AF2)
private val Periwinkle = Color(0xFF5D7AFE)
private val Orchid = Color(0xFFFF94D5)
private val Peach = Color(0xFFFFBE91)
private val Starlight = Color(0xFFE0CBF6)

internal enum class SpacePlanet(val body: Color, val mark: Color) {
    DOWNLOAD(Color(0xFFB46BE6), Orchid),
    LIBRARY(Color(0xFFD878BA), Peach),
    WATCHERS(Color(0xFF546DED), Color(0xFFA5B3FF)),
    SETTINGS(Color(0xFFC2B4FF), Color.Transparent),
}

@Composable
internal fun SpaceStarfield() {
    val twinkle = rememberInfiniteTransition(label = "starfield_twinkle")
    val phase by
        twinkle.animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 6000, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            label = "starfield_phase",
        )
    Canvas(Modifier.fillMaxSize()) {
        val tile = 128.dp.toPx()
        val random = Random(74)
        val columns = (size.width / tile).roundToInt() + 1
        val rows = (size.height / tile).roundToInt() + 1
        repeat(rows) { row ->
            repeat(columns) { column ->
                repeat(3) {
                    val point = Offset((column + random.nextFloat()) * tile, (row + random.nextFloat()) * tile)
                    val starPhase = random.nextFloat() * (2 * PI).toFloat()
                    val radius = if (it == 0) 0.9.dp.toPx() else 0.55.dp.toPx()
                    val baseAlpha = if (it == 0) 0.54f else 0.35f
                    val wave = 0.5f + 0.5f * sin(phase + starPhase)
                    val alpha = (baseAlpha * (1f + 0.9f * wave)).coerceAtMost(0.95f)
                    drawCircle(Starlight, radius = radius, center = point, alpha = alpha)
                }
            }
        }
    }
}

@Composable
internal fun SpaceScreenHeader(
    title: String,
    planet: SpacePlanet,
) {
    val sky = MaterialTheme.colorScheme.background
    Box(
        modifier = Modifier.fillMaxWidth().heightIn(min = 132.dp).clipToBounds(),
        contentAlignment = Alignment.CenterStart,
    ) {
        Canvas(Modifier.matchParentSize()) {
            val radius = minOf(size.width * 0.102f, 46.dp.toPx())
            val planetX = if (layoutDirection == LayoutDirection.Ltr) 0.81f else 0.19f
            val planetCenter = Offset(size.width * planetX, size.height * 0.39f)
            drawHorizon(planetCenter.x)
            drawHeaderPlanet(planet, planetCenter, radius, sky)
            val star = planetCenter + Offset(-radius * 1.33f, -radius * 0.76f)
            drawPath(starPath(star, 5.dp.toPx()), Starlight)
        }
        Column(
            modifier = Modifier.fillMaxWidth(0.68f).padding(start = 18.dp, end = 6.dp, top = 16.dp, bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.app_name).uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, letterSpacing = 1.sp),
                color = MaterialTheme.colorScheme.tertiary,
            )
            Text(
                text = title,
                modifier = Modifier.semantics { heading() },
                style =
                    MaterialTheme.typography.displaySmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 39.sp,
                        lineHeight = 43.sp,
                        letterSpacing = (-1.6).sp,
                    ),
            )
        }
    }
}

@Composable
internal fun SpaceNavPlanet() {
    Canvas(Modifier.size(width = 50.dp, height = 32.dp)) {
        val body = Size(39.dp.toPx(), 27.dp.toPx())
        drawOrbit(Orchid, center, size.width, 13.dp.toPx(), front = false)
        drawOval(Color(0xFF4A3AB5), center - Offset(body.width / 2, body.height / 2), body)
        drawOrbit(Orchid, center, size.width, 13.dp.toPx(), front = true)
    }
}

@Composable
internal fun SpaceJobProgress(progress: Float) {
    val track = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.size(36.dp).progressSemantics(progress)) {
        val strokeWidth = 2.5.dp.toPx()
        val diameter = size.minDimension - strokeWidth
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        drawCircle(track, radius = diameter / 2, style = stroke)
        drawArc(
            color = Orchid,
            startAngle = -90f,
            sweepAngle = progress * 360,
            useCenter = false,
            topLeft = Offset(strokeWidth / 2, strokeWidth / 2),
            size = Size(diameter, diameter),
            style = stroke,
        )
        drawCircle(Color(0xFF392650), radius = size.minDimension * 0.35f)
        drawCircle(Orchid, radius = 3.dp.toPx(), center = center - Offset(3.dp.toPx(), 3.dp.toPx()))
    }
}

private fun DrawScope.drawHeaderPlanet(
    planet: SpacePlanet,
    position: Offset,
    radius: Float,
    sky: Color,
) {
    if (planet == SpacePlanet.SETTINGS) {
        val crescent =
            Path().apply {
                addOval(Rect(position, radius))
            }
        clipPath(crescent) {
            drawCircle(planet.body, radius, position)
            drawCircle(sky, radius * 0.92f, position + Offset(radius * 0.53f, -radius * 0.41f))
        }
        return
    }

    val orbitWidth = radius * 2.76f
    val orbitHeight = radius * 0.69f
    drawOrbit(Peach, position, orbitWidth, orbitHeight, front = false)
    val outline =
        Path().apply {
            addOval(Rect(position, radius))
        }
    clipPath(outline) {
        drawCircle(planet.body, radius, position)
        drawOval(
            color = planet.mark,
            topLeft = position - Offset(radius * 0.67f, radius * 0.66f),
            size = Size(radius * 0.72f, radius * 0.54f),
        )
        drawOval(
            color = if (planet == SpacePlanet.DOWNLOAD) Color(0xFFFDADAD) else planet.mark.copy(alpha = 0.62f),
            topLeft = position + Offset(radius * 0.20f, -radius * 0.28f),
            size = Size(radius * 0.98f, radius * 0.73f),
        )
        drawOval(
            color = Periwinkle.copy(alpha = 0.53f),
            topLeft = position + Offset(-radius * 0.73f, radius * 0.41f),
            size = Size(radius * 1.19f, radius * 0.83f),
        )
    }
    drawOrbit(Peach, position, orbitWidth, orbitHeight, front = true)
}

private fun DrawScope.drawOrbit(
    color: Color,
    position: Offset,
    width: Float,
    height: Float,
    front: Boolean,
) {
    rotate(-25f, position) {
        drawArc(
            color = color,
            startAngle = if (front) 0f else 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = position - Offset(width / 2, height / 2),
            size = Size(width, height),
            style = Stroke(width = 1.35.dp.toPx(), cap = StrokeCap.Round),
        )
        if (front) {
            drawCircle(color, 2.dp.toPx(), position + Offset(width * 0.48f, height * 0.14f))
        }
    }
}

private fun DrawScope.drawHorizon(planetX: Float) {
    val horizonWidth = size.width * 0.73f
    val horizonHeight = 92.dp.toPx()
    val outward = if (planetX > center.x) 1 else -1
    val position = Offset(planetX + outward * horizonWidth * 0.14f, size.height + horizonHeight * 0.24f)
    val topLeft = position - Offset(horizonWidth / 2, horizonHeight / 2)
    val dimensions = Size(horizonWidth, horizonHeight)
    rotate(-15f * outward, position) {
        drawOval(Cobalt.copy(alpha = 0.79f), topLeft, dimensions)
        drawOval(Periwinkle, topLeft, dimensions, style = Stroke(width = 1.dp.toPx()))
    }
}

private fun starPath(
    center: Offset,
    radius: Float,
): Path =
    Path().apply {
        val inset = radius * 0.30f
        moveTo(center.x, center.y - radius)
        lineTo(center.x + inset, center.y - inset)
        lineTo(center.x + radius, center.y)
        lineTo(center.x + inset, center.y + inset)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - inset, center.y + inset)
        lineTo(center.x - radius, center.y)
        lineTo(center.x - inset, center.y - inset)
        close()
    }
