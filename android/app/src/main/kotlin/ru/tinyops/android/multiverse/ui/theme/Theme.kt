package ru.tinyops.android.multiverse.ui.theme

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MultiverseTheme(content: @Composable () -> Unit) {
    MaterialExpressiveTheme(
        colorScheme = SpaceColorScheme,
        motionScheme = MotionScheme.expressive(),
        typography = MultiverseTypography,
        shapes = SpaceShapes,
        content = content,
    )
}
