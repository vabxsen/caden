package com.vabxsen.caden.ui.make

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.toOffset

/**
 * Press and hold an item in a lazy grid, then drag it to a new place. The others make way as it passes over them, and
 * the grid scrolls when it nears the top or bottom edge. The grid must hold only the items that can move.
 */
@Stable
class ReorderState internal constructor(private val grid: LazyGridState, private val move: (Int, Int) -> Unit) {

    /** The key of the item being dragged. */
    var dragged by mutableStateOf<Any?>(null)
        private set

    /** Where the dragged item's top-left is, in the grid's window. */
    private var position by mutableStateOf(Offset.Zero)

    /** Where [position] was, from top to bottom, when the item was picked up. */
    private var startY = 0f

    private val item: LazyGridItemInfo?
        get() = dragged?.let { key -> grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } }

    /** How far to draw the dragged item from where the grid puts it. */
    val shift: Offset get() = item?.let { position - it.offset.toOffset() } ?: Offset.Zero

    internal fun start(at: Offset): Boolean {
        // The grid measures items from the end of its top padding, touches from its edge.
        val point = at - Offset(0f, grid.layoutInfo.beforeContentPadding.toFloat())
        val hit = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.contains(point) } ?: return false
        dragged = hit.key
        position = hit.offset.toOffset()
        startY = position.y
        return true
    }

    internal fun drag(by: Offset) {
        position += by
        settle()
    }

    internal fun stop() {
        dragged = null
    }

    /** Moves the dragged item to the place of whichever item its middle is over. */
    private fun settle() {
        val item = item ?: return
        val middle = position + Offset(item.size.width / 2f, item.size.height / 2f)
        val over = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.contains(middle) } ?: return
        if (over.index == item.index) return
        // The grid keeps its first item in view by key; when that one moves, it would scroll along with it.
        if (item.index == grid.firstVisibleItemIndex || over.index == grid.firstVisibleItemIndex) {
            grid.requestScrollToItem(grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset)
        }
        move(item.index, over.index)
    }

    /**
     * How far to scroll this frame: more the further the item is past the edge, up to [maxStep] at half its height.
     * An item picked up where the edge already cuts it off only scrolls the grid once it's dragged that way.
     */
    private fun edgeScroll(maxStep: Float): Float {
        val item = item ?: return 0f
        val info = grid.layoutInfo
        val travelled = position.y - startY
        val above = minOf(info.viewportStartOffset + info.beforeContentPadding - position.y, -travelled)
        val below = minOf(position.y + item.size.height - (info.viewportEndOffset - info.afterContentPadding), travelled)
        val full = item.size.height / 2f
        return when {
            above > 0 -> -(above / full).coerceAtMost(1f) * maxStep
            below > 0 -> (below / full).coerceAtMost(1f) * maxStep
            else -> 0f
        }
    }

    internal suspend fun scrollWhileDragging(maxStep: Float) {
        while (dragged != null) {
            withFrameNanos { }
            val step = edgeScroll(maxStep)
            // Straight to the grid: moving the first item stops any scroll going on, which with `scrollBy` could end
            // this loop too.
            if (step != 0f && grid.dispatchRawDelta(step) != 0f) settle()
        }
    }

    private fun LazyGridItemInfo.contains(point: Offset): Boolean =
        point.x >= offset.x && point.x < offset.x + size.width && point.y >= offset.y && point.y < offset.y + size.height
}

@Composable
fun rememberReorderState(grid: LazyGridState, maxScrollStep: Float, onMove: (Int, Int) -> Unit): ReorderState {
    val currentOnMove by rememberUpdatedState(onMove)
    val state = remember(grid) { ReorderState(grid) { from, to -> currentOnMove(from, to) } }
    LaunchedEffect(state, state.dragged) { state.scrollWhileDragging(maxScrollStep) }
    return state
}

/**
 * Lets the items of the lazy grid this is on be dragged by [state]. [onStart] runs when an item is picked up.
 *
 * Once an item is held, this takes every movement in the first pass, before the grid and the item see it. Otherwise a
 * quick move right after the hold would scroll the grid, and letting go would count as a tap on the item.
 */
fun Modifier.reorderable(state: ReorderState, onStart: () -> Unit): Modifier = pointerInput(state) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
        if (!state.start(held.position)) return@awaitEachGesture
        onStart()
        try {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == held.id } ?: break
                val moved = change.positionChange()
                change.consume()
                if (!change.pressed) break
                state.drag(moved)
            }
        } finally {
            state.stop()
        }
    }
}
