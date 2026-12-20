package com.muddassir.safina

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** How fast a page scrolls itself. Shared by the Quran and the category readers. */
internal enum class AutoScrollSpeed(val dpPerSecond: Float, @param:StringRes val label: Int) {
    OFF(0f, R.string.quran_scroll_off),
    SLOW(15f, R.string.quran_scroll_slow),
    NORMAL(28f, R.string.quran_scroll_normal),
    FAST(48f, R.string.quran_scroll_fast)
}

/**
 * Moves the page until [speed] is OFF. Dragging or flinging only adds to the movement:
 * [LazyListState.dispatchRawDelta] doesn't take the scroll lock, which a touch would
 * otherwise win and end the scrolling for good.
 */
@Composable
internal fun AutoScrollEffect(listState: LazyListState, speed: AutoScrollSpeed) {
    val pxPerSecond = with(LocalDensity.current) { speed.dpPerSecond.dp.toPx() }
    LaunchedEffect(listState, pxPerSecond) {
        if (pxPerSecond <= 0f) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            // Timed per frame, so the pace is the same at 60 and 120 Hz; capped after a pause.
            val seconds = ((now - previous) / 1_000_000_000f).coerceAtMost(0.1f)
            previous = now
            if (listState.canScrollForward) listState.dispatchRawDelta(pxPerSecond * seconds)
        }
    }
}

/** The speed icon and its menu. The chosen speed is highlighted. */
@Composable
internal fun AutoScrollButton(speed: AutoScrollSpeed, idleTint: Color, onSpeed: (AutoScrollSpeed) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                Icons.Filled.Speed,
                contentDescription = stringResource(R.string.quran_reader_auto_scroll),
                tint = if (speed == AutoScrollSpeed.OFF) idleTint else accent
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(R.string.quran_scroll_speed),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                enabled = false,
                onClick = {}
            )
            AutoScrollSpeed.entries.forEach { option ->
                val chosen = option == speed
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(option.label),
                            color = if (chosen) accent else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    modifier = Modifier
                        .background(if (chosen) accent.copy(alpha = 0.18f) else Color.Transparent)
                        .semantics { selected = chosen },
                    onClick = {
                        open = false
                        onSpeed(option)
                    }
                )
            }
        }
    }
}
