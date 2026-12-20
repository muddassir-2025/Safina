package com.muddassir.safina

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/* ------------------------------------------------------------------ */
/* Floating glass navigation bar                                       */
/* ------------------------------------------------------------------ */

private val BarHeight = 60.dp
private val BarMargin = 12.dp
private val ItemWidth = 56.dp
private val ActiveItemWidth = 108.dp
private val ItemInset = 6.dp

/**
 * Space the floating bar covers at the bottom of the screen. Scrolling content
 * runs under the bar and adds this to its bottom padding. Zero where there is no bar.
 */
internal val LocalBottomBarSpace = compositionLocalOf { 0.dp }

@Composable
internal fun bottomBarSpace(): Dp =
    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + BarHeight + BarMargin * 2

/** Android 12 is the first version that can blur a layer while drawing. */
private val CAN_BLUR = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** The screen behind the bar, recorded so the bar can draw it blurred. */
internal class GlassBackdrop(val layer: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
}

@Composable
internal fun rememberGlassBackdrop(): GlassBackdrop? {
    if (!CAN_BLUR) return null
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassBackdrop(layer) }
}

internal fun Modifier.recordBackdrop(backdrop: GlassBackdrop?): Modifier =
    if (backdrop == null) this
    else onGloballyPositioned { backdrop.origin = it.positionInRoot() }
        .drawWithContent {
            backdrop.layer.record { this@drawWithContent.drawContent() }
            drawLayer(backdrop.layer)
        }

/** Pass a null [backdrop] where the screen can't be recorded; the bar is then nearly opaque. */
@Composable
internal fun SafinaBottomBar(
    current: AppTab,
    backdrop: GlassBackdrop?,
    modifier: Modifier = Modifier,
    onSelect: (AppTab) -> Unit
) {
    val palette = LocalSafinaPalette.current
    // Clear glass: just enough of the surface colour to keep the icons readable.
    val fill = palette.surface.copy(alpha = if (backdrop == null) 0.72f else if (palette.surface.luminance() < 0.5f) 0.32f else 0.5f)
    val motion = spring<Dp>(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
    val indicatorX by animateDpAsState(ItemWidth * current.ordinal, motion, label = "indicator")
    val blurred = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier
            .fillMaxWidth()
            .padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + BarMargin),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .shadow(10.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.35f))
                .clip(CircleShape)
                .onGloballyPositioned { origin = it.positionInRoot() }
                .drawBehind {
                    if (backdrop == null) return@drawBehind
                    val radius = 9.dp.toPx()
                    blurred.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                    blurred.record {
                        translate(backdrop.origin.x - origin.x, backdrop.origin.y - origin.y) {
                            drawLayer(backdrop.layer)
                        }
                    }
                    // What's underneath is sharp; cover it before drawing the blurred copy.
                    drawRect(palette.backdropBottom)
                    drawLayer(blurred)
                }
                .background(fill)
                .border(1.dp, glassRim(), CircleShape)
                .padding(ItemInset)
                .height(BarHeight - ItemInset * 2)
        ) {
            Box(
                Modifier
                    .offset { androidx.compose.ui.unit.IntOffset(indicatorX.roundToPx(), 0) }
                    .width(ActiveItemWidth)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(palette.ink.copy(alpha = 0.10f))
            )
            Row {
                AppTab.entries.forEach { tab ->
                    val selected = tab == current
                    val width by animateDpAsState(if (selected) ActiveItemWidth else ItemWidth, motion, label = "width")
                    val tint by animateColorAsState(palette.ink.copy(alpha = if (selected) 1f else 0.72f), label = "tint")
                    Row(
                        Modifier
                            .width(width)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .selectable(
                                selected = selected,
                                role = Role.Tab,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onSelect(tab) }
                            )
                            .semantics { contentDescription = tab.label },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(tab.icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                        AnimatedVisibility(
                            selected,
                            enter = fadeIn() + expandHorizontally(),
                            exit = fadeOut() + shrinkHorizontally()
                        ) {
                            Text(
                                tab.label,
                                fontSize = 13.sp,
                                color = palette.ink,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(start = 7.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
