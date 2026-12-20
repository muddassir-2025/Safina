package com.muddassir.safina

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/* The app's glass: a see-through fill with light on its edges. Used by the bar, cards, panels and buttons. */

private val isDark: Boolean @Composable get() = LocalSafinaPalette.current.surface.luminance() < 0.5f

/** Light catching the top and bottom edge, as on a lens. */
@Composable
internal fun glassRim(): Brush {
    val dark = isDark
    return Brush.verticalGradient(
        0f to Color.White.copy(alpha = if (dark) 0.30f else 1f),
        0.45f to if (dark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.06f),
        1f to if (dark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f)
    )
}

/** See-through fill, a little brighter at the top. */
@Composable
internal fun glassFill(): Brush {
    val dark = isDark
    return Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = if (dark) 0.13f else 0.82f),
            Color.White.copy(alpha = if (dark) 0.06f else 0.50f)
        )
    )
}

@Composable
internal fun Modifier.glass(shape: Shape): Modifier =
    clip(shape).background(glassFill()).background(glassSheen()).border(1.dp, glassRim(), shape)

/** Light falling on the glass from the top left corner. */
@Composable
private fun glassSheen(): Brush {
    val light = Color.White.copy(alpha = if (isDark) 0.07f else 0.55f)
    return Brush.linearGradient(0f to light, 0.45f to Color.Transparent)
}

/** Glass for cards. In the light theme a soft shadow lifts it off the page; on black a shadow can't be seen. */
@Composable
internal fun Modifier.glassCard(shape: Shape): Modifier {
    if (isDark) return glass(shape)
    return shadow(
        7.dp, shape, clip = false,
        ambientColor = Color.Black.copy(alpha = 0.22f), spotColor = Color.Black.copy(alpha = 0.20f)
    )
        // The shadow would show through the glass.
        .background(LocalSafinaPalette.current.backdropMid, shape)
        .glass(shape)
}
