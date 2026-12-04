package ru.tinyops.android.multiverse.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val SpaceColorScheme =
    darkColorScheme(
        primary = Color(0xFF5D7AFE),
        onPrimary = Color(0xFF0E0A23),
        primaryContainer = Color(0xFF27205D),
        onPrimaryContainer = Color(0xFFE2E2FF),
        inversePrimary = Color(0xFF314AF2),
        secondary = Color(0xFFFFBE91),
        onSecondary = Color(0xFF351A23),
        secondaryContainer = Color(0xFF513047),
        onSecondaryContainer = Color(0xFFFFDEC7),
        tertiary = Color(0xFFFF94D5),
        onTertiary = Color(0xFF371431),
        tertiaryContainer = Color(0xFF5A2B5C),
        onTertiaryContainer = Color(0xFFFFD6EF),
        background = Color(0xFF160F20),
        onBackground = Color(0xFFFFF8FC),
        surface = Color(0xFF20152B),
        onSurface = Color(0xFFFFF8FC),
        surfaceVariant = Color(0xFF382849),
        onSurfaceVariant = Color(0xFFCAB9D2),
        surfaceContainerLowest = Color(0xFF150F2B),
        surfaceContainerLow = Color(0xFF23182C),
        surfaceContainer = Color(0xFF2B1E36),
        surfaceContainerHigh = Color(0xFF322340),
        surfaceContainerHighest = Color(0xFF3A2C50),
        outline = Color(0xFF9C88AB),
        outlineVariant = Color(0xFF594564),
        inverseSurface = Color(0xFFEBDDFA),
        inverseOnSurface = Color(0xFF30213E),
    )

private val ShipColorScheme =
    lightColorScheme(
        primary = Color(0xFF3343CA),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFEDECFB),
        onPrimaryContainer = Color(0xFF292764),
        inversePrimary = Color(0xFFB8C3FF),
        secondary = Color(0xFF714A36),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFF9E5D8),
        onSecondaryContainer = Color(0xFF3D251A),
        tertiary = Color(0xFF873B78),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFF5DDF0),
        onTertiaryContainer = Color(0xFF4E1944),
        background = Color(0xFFFCF9F6),
        onBackground = Color(0xFF241B31),
        surface = Color(0xFFFFFCFB),
        onSurface = Color(0xFF241B31),
        surfaceVariant = Color(0xFFECE5EF),
        onSurfaceVariant = Color(0xFF635B70),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFFFFCFB),
        surfaceContainer = Color(0xFFF6F0F7),
        surfaceContainerHigh = Color(0xFFF1EAF5),
        surfaceContainerHighest = Color(0xFFECE5F1),
        outline = Color(0xFF847890),
        outlineVariant = Color(0xFFE7DFE7),
        inverseSurface = Color(0xFF362B43),
        inverseOnSurface = Color(0xFFFFF8FC),
    )

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MultiverseTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialExpressiveTheme(
        colorScheme = if (darkTheme) SpaceColorScheme else ShipColorScheme,
        motionScheme = MotionScheme.expressive(),
        typography = MultiverseTypography,
        shapes = SpaceShapes,
        content = content,
    )
}
