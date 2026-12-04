package ru.tinyops.android.multiverse.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

internal val SpaceShapes =
    Shapes(
        extraSmall = RoundedCornerShape(8.dp, 8.dp, 8.dp, 3.dp),
        small = RoundedCornerShape(12.dp, 12.dp, 12.dp, 4.dp),
        medium = RoundedCornerShape(16.dp, 16.dp, 16.dp, 5.dp),
        large = RoundedCornerShape(20.dp, 20.dp, 20.dp, 7.dp),
        extraLarge = RoundedCornerShape(28.dp, 28.dp, 28.dp, 10.dp),
    )
