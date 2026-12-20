package com.muddassir.safina

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/* ------------------------------------------------------------------ */
/* Hold a card and drag it to a new place                              */
/* ------------------------------------------------------------------ */

/** The order shown while a card is dragged. The real list changes once, when the card is dropped. */
internal class DragReorderState(private val list: LazyListState) {
    var ids by mutableStateOf<List<String>>(emptyList())
    var dragging by mutableStateOf<String?>(null)
        private set

    /** Top edge of the dragged card inside the list, following the finger. */
    private var top by mutableFloatStateOf(0f)

    private fun item(id: String?) = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }

    fun start(id: String) {
        val card = item(id) ?: return
        top = card.offset.toFloat()
        dragging = id
    }

    fun dragBy(amount: Float) { top += amount }

    fun stop() { dragging = null }

    fun translation(id: String): Float = item(id)?.let { top - it.offset } ?: 0f

    /** Runs once a frame, so every step sees the layout left by the one before. */
    fun step(edge: Float, bottomInset: Float, maxScroll: Float) {
        val card = item(dragging) ?: return
        val bottom = top + card.size
        val info = list.layoutInfo
        val overTop = info.viewportStartOffset + edge - top
        val overBottom = bottom - (info.viewportEndOffset - bottomInset - edge)
        if (overTop > 0f) list.dispatchRawDelta(-maxScroll * (overTop / edge).coerceAtMost(1f))
        else if (overBottom > 0f) list.dispatchRawDelta(maxScroll * (overBottom / edge).coerceAtMost(1f))

        val others = info.visibleItemsInfo.filter { it.key in ids && it.key != card.key }
        val target = others.lastOrNull { it.index > card.index && bottom > it.offset + it.size / 2f }
            ?: others.firstOrNull { it.index < card.index && top < it.offset + it.size / 2f }
            ?: return
        // Hold the scroll position; the list would otherwise follow its first card.
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        ids = ids.toMutableList().apply {
            val to = indexOf(target.key)
            remove(card.key)
            add(to, card.key as String)
        }
    }
}

@Composable
internal fun rememberDragReorder(list: LazyListState, ids: List<String>): DragReorderState {
    val state = remember(list) { DragReorderState(list) }
    remember(state, ids) { state.ids = ids }
    val density = LocalDensity.current
    val inset = with(density) { LocalBottomBarSpace.current.toPx() }
    val active = state.dragging != null
    LaunchedEffect(active) {
        val edge = with(density) { 56.dp.toPx() }
        val speed = with(density) { 11.dp.toPx() }
        while (active) withFrameNanos { state.step(edge, inset, speed) }
    }
    return state
}

/** Puts the items in the order being shown. */
internal fun <T> DragReorderState.arrange(items: List<T>, id: (T) -> String): List<T> {
    val byId = items.associateBy(id)
    return ids.mapNotNull { byId[it] }.takeIf { it.size == items.size } ?: items
}

/** [onMove] gets the old and new position in [source]. */
@Composable
internal fun LazyItemScope.draggableCard(
    state: DragReorderState,
    id: String,
    source: List<String>,
    enabled: Boolean = true,
    onMove: (Int, Int) -> Unit
): Modifier {
    if (!enabled) return Modifier.animateItem()
    val latestSource by rememberUpdatedState(source)
    val latestMove by rememberUpdatedState(onMove)
    val haptics = LocalHapticFeedback.current
    val dragged = state.dragging == id
    val at = source.indexOf(id)
    return Modifier
        .zIndex(if (dragged) 1f else 0f)
        .then(if (dragged) Modifier else Modifier.animateItem())
        .graphicsLayer {
            if (state.dragging == id) {
                translationY = state.translation(id)
                scaleX = 1.02f
                scaleY = 1.02f
            }
        }
        .semantics {
            customActions = listOfNotNull(
                CustomAccessibilityAction("Move up") { latestMove(at, at - 1); true }.takeIf { at > 0 },
                CustomAccessibilityAction("Move down") { latestMove(at, at + 1); true }.takeIf { at in 0 until source.lastIndex }
            )
        }
        .pointerInput(id) {
            fun drop() {
                state.stop()
                val from = latestSource.indexOf(id)
                val to = state.ids.indexOf(id)
                if (from >= 0 && to >= 0 && from != to) latestMove(from, to)
            }
            // Read before the card's own click handling, which would otherwise swallow the movement.
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val gaveUp = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed ||
                            (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                        ) break
                    }
                    true
                }
                if (gaveUp != null) return@awaitEachGesture
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                state.start(id)
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        state.dragBy(change.positionChange().y)
                        change.consume()
                        if (!change.pressed) break
                    }
                } finally {
                    drop()
                }
            }
        }
}
