package ru.tinyops.android.multiverse.ui.theme

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.tinyops.android.multiverse.R

internal enum class ShipInterior(
    @get:DrawableRes val artwork: Int,
    @get:StringRes val deck: Int,
    @get:StringRes val description: Int,
    val wall: Color,
) {
    BRIDGE(R.drawable.ship_bridge, R.string.app_name, R.string.ship_bridge_description, Color(0xFFF5EFEC)),
    LOUNGE(R.drawable.ship_lounge, R.string.ship_lounge, R.string.ship_lounge_description, Color(0xFFF9EDDF)),
    OBSERVATORY(
        R.drawable.ship_observatory,
        R.string.ship_observatory,
        R.string.ship_observatory_description,
        Color(0xFFF1EAF5),
    ),
    WORKSHOP(R.drawable.ship_workshop, R.string.ship_workshop, R.string.ship_workshop_description, Color(0xFFF6EDE4)),
}

@Composable
internal fun ShipScreenHeader(
    title: String,
    interior: ShipInterior,
) {
    val background = MaterialTheme.colorScheme.background
    BoxWithConstraints(Modifier.fillMaxWidth().clipToBounds()) {
        val headerHeight = minOf(maxWidth * 0.62f, maxHeight * 0.42f, 232.dp)
        val artworkWidth = minOf(maxWidth, maxOf(320.dp, headerHeight * 1.8f))
        val descriptionWidth = minOf(maxWidth * 0.38f, 150.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = headerHeight)
                .background(Brush.verticalGradient(0.78f to interior.wall, 1f to background)),
        ) {
            ShipBackdrop(interior, artworkWidth, background, Modifier.matchParentSize())
            Column(
                modifier = Modifier.fillMaxWidth(0.66f).padding(start = 18.dp, end = 6.dp, top = 34.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Text(
                    text = stringResource(interior.deck).uppercase(),
                    color = MaterialTheme.colorScheme.tertiary,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, letterSpacing = 1.sp),
                )
                Text(
                    text = title,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.displaySmall,
                )
                Text(
                    text = stringResource(interior.description),
                    modifier = Modifier.widthIn(max = descriptionWidth),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun ShipBackdrop(
    interior: ShipInterior,
    artworkWidth: Dp,
    background: Color,
    modifier: Modifier = Modifier,
) {
    val leftToRight = LocalLayoutDirection.current == LayoutDirection.Ltr
    val fade =
        if (leftToRight) {
            Brush.horizontalGradient(
                0.1f to interior.wall,
                0.38f to interior.wall.copy(alpha = 0.88f),
                0.6f to Color.Transparent,
            )
        } else {
            Brush.horizontalGradient(
                0.4f to Color.Transparent,
                0.62f to interior.wall.copy(alpha = 0.88f),
                0.9f to interior.wall,
            )
        }
    Box(modifier, contentAlignment = Alignment.CenterEnd) {
        Box(Modifier.fillMaxHeight().width(artworkWidth).clipToBounds()) {
            Image(
                painter = painterResource(interior.artwork),
                contentDescription = null,
                modifier = Modifier.matchParentSize().graphicsLayer { scaleX = if (leftToRight) 1f else -1f },
                alignment = AbsoluteAlignment.CenterRight,
                contentScale = ContentScale.Crop,
            )
            Box(Modifier.matchParentSize().background(fade))
        }
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to interior.wall,
                        0.18f to Color.Transparent,
                        0.82f to Color.Transparent,
                        1f to background,
                    ),
                ),
        )
    }
}
