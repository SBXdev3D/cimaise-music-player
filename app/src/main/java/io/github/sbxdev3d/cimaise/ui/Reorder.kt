package io.github.sbxdev3d.cimaise.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.sbxdev3d.cimaise.playback.moved
import kotlinx.coroutines.delay

/** How long a dropped row keeps its new place while the player has not answered. */
private const val ANSWER_MS = 500L

/**
 * Moves one row of a list with the finger. The rows only change place on screen; the list itself is
 * changed once, when the finger lifts.
 */
@Stable
class ReorderState(private val list: LazyListState) {
    /** The row that is held or was just dropped: where it was, and where it is now. */
    private var from by mutableIntStateOf(-1)
    private var to by mutableIntStateOf(-1)

    /** The top of the held row, from the top of the list. */
    private var top by mutableFloatStateOf(0f)

    var held by mutableStateOf<String?>(null)
        private set
    var dropped by mutableStateOf(false)
        private set

    fun <T> shown(rows: List<T>): List<T> =
        if (from in rows.indices && to in rows.indices) rows.moved(from, to) else rows

    /** How far the held row is from the place the list gives it. */
    val offset: Float get() = heldRow()?.let { top - it.offset } ?: 0f

    fun start(key: String) {
        val row = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return
        from = row.index
        to = row.index
        top = row.offset.toFloat()
        dropped = false
        held = key
    }

    fun dragBy(delta: Float) {
        if (held == null) return
        top += delta
        follow()
    }

    /** The row takes the place of the one its middle is over. */
    private fun follow() {
        val row = heldRow() ?: return
        val middle = top + row.size / 2f
        val over = list.layoutInfo.visibleItemsInfo
            .firstOrNull { middle >= it.offset && middle < it.offset + it.size } ?: return
        if (over.index == to) return
        // The list follows its first row by its key, and would scroll along with it.
        if (list.firstVisibleItemIndex in listOf(to, over.index)) {
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }
        to = over.index
    }

    /** Scrolls while the row is held against the top or the bottom of the list. */
    suspend fun scrollAtEdges(maxStep: Float) {
        while (true) {
            withFrameNanos { }
            val row = heldRow() ?: continue
            val info = list.layoutInfo
            val above = info.viewportStartOffset - top
            val below = top + row.size - info.viewportEndOffset
            val step = when {
                above > 0 -> -above
                below > 0 -> below
                else -> continue
            }
            if (list.scrollBy((step / 4).coerceIn(-maxStep, maxStep)) != 0f) follow()
        }
    }

    fun drop(onMove: (from: Int, to: Int) -> Unit) {
        if (held == null) return
        held = null
        if (from == to) reset() else {
            dropped = true
            onMove(from, to)
        }
    }

    fun release() {
        if (held != null) reset()
    }

    fun reset() {
        held = null
        dropped = false
        from = -1
        to = -1
    }

    private fun heldRow(): LazyListItemInfo? = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == held }
}

/** [rows] tells one content of the list from another: with a new one, a move starts afresh. */
@Composable
fun rememberReorderState(list: LazyListState, rows: List<String>): ReorderState {
    val state = remember(list, rows) { ReorderState(list) }
    val maxStep = with(LocalDensity.current) { 14.dp.toPx() }
    LaunchedEffect(state, state.held) { if (state.held != null) state.scrollAtEdges(maxStep) }
    LaunchedEffect(state, state.dropped) {
        if (state.dropped) {
            delay(ANSWER_MS)
            state.reset()
        }
    }
    return state
}

/** The part of a row that moves it. It reacts at once, without waiting for a long press. */
fun Modifier.reorderHandle(state: ReorderState, key: String, onMove: (from: Int, to: Int) -> Unit): Modifier = composed {
    val move by rememberUpdatedState(onMove)
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    onPlaced { place[0] = it }.pointerInput(state, key) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            // The handle moves with its row, so the finger is followed on the screen and not on the handle.
            var y = place[0]?.localToRoot(down.position)?.y ?: return@awaitEachGesture
            state.start(key)
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    val now = place[0]?.takeIf { it.isAttached }?.localToRoot(change.position)?.y ?: break
                    if (change.positionChange().y != 0f || now != y) state.dragBy(now - y)
                    y = now
                    change.consume()
                }
                state.drop(move)
            } finally {
                // Does nothing after a drop. When the list changed under the finger, the move is given up.
                state.release()
            }
        }
    }
}
