package io.github.sbxdev3d.cimaise.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.media3.common.MediaItem
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.formatListening
import io.github.sbxdev3d.cimaise.playback.PlayerConnection
import io.github.sbxdev3d.cimaise.playback.PlayerState
import io.github.sbxdev3d.cimaise.playback.RemovedTrack
import io.github.sbxdev3d.cimaise.playback.albumId
import io.github.sbxdev3d.cimaise.playback.artist
import io.github.sbxdev3d.cimaise.playback.remainingMs
import io.github.sbxdev3d.cimaise.playback.rowKeys
import io.github.sbxdev3d.cimaise.playback.title
import io.github.sbxdev3d.cimaise.playback.trackDurationMs
import kotlin.math.abs
import kotlin.math.sign

private class PlaylistRow(val index: Int, val key: String, val item: MediaItem)

@Composable
fun PlaylistScreen(state: PlayerState, player: PlayerConnection, onRemoved: (RemovedTrack) -> Unit) {
    Column {
        ScreenHeader(stringResource(R.string.playlist)) {
            if (state.queue.isNotEmpty()) {
                TextAction(R.drawable.ic_close, stringResource(R.string.clear), player::clear, Modifier.padding(end = 12.dp))
            }
        }
        if (state.queue.isEmpty()) {
            Message(stringResource(R.string.playlist_empty))
            return
        }
        TimeLeft(state, player)

        val keys = remember(state.queue) { rowKeys(state.queue.map { it.mediaId }) }
        val rows = remember(state.queue) { state.queue.mapIndexed { i, item -> PlaylistRow(i, keys[i], item) } }
        // Opens on the track being played.
        val list = rememberLazyListState(initialFirstVisibleItemIndex = state.index)
        val reorder = rememberReorderState(list, keys)
        val remove = { index: Int -> player.remove(index)?.let(onRemoved) }

        LazyColumn(state = list, contentPadding = PaddingValues(bottom = 28.dp)) {
            itemsIndexed(reorder.shown(rows), key = { _, row -> row.key }) { _, row ->
                val held = reorder.held == row.key
                SwipeToRemove(
                    queue = state.queue,
                    enabled = reorder.held == null,
                    onRemove = { remove(row.index) },
                    modifier = if (held) {
                        Modifier.zIndex(1f).graphicsLayer { translationY = reorder.offset }
                    } else {
                        Modifier.animateItem()
                    },
                ) {
                    LineRow(
                        onClick = { player.jumpTo(row.index) },
                        // Swiping and dragging are out of reach for screen readers.
                        actions = rowActions(row, state.queue.lastIndex, player::move) { remove(row.index) },
                    ) {
                        Cover(row.item.albumId, Modifier.size(44.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                row.item.title,
                                style = if (row.index == state.index) {
                                    MaterialTheme.typography.titleMedium
                                } else {
                                    MaterialTheme.typography.bodyLarge
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            SmallLine(row.item.artist)
                        }
                        Box(
                            contentAlignment = Alignment.CenterEnd,
                            modifier = Modifier
                                .size(48.dp)
                                .reorderHandle(reorder, row.key, player::move),
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_drag),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rowActions(
    row: PlaylistRow,
    last: Int,
    onMove: (from: Int, to: Int) -> Unit,
    onRemove: () -> Unit,
): List<CustomAccessibilityAction> {
    fun action(label: String, run: () -> Unit) = CustomAccessibilityAction(label) {
        run()
        true
    }
    return listOfNotNull(
        action(stringResource(R.string.remove), onRemove),
        if (row.index > 0) action(stringResource(R.string.move_up)) { onMove(row.index, row.index - 1) } else null,
        if (row.index < last) action(stringResource(R.string.move_down)) { onMove(row.index, row.index + 1) } else null,
    )
}

@Composable
private fun TimeLeft(state: PlayerState, player: PlayerConnection) {
    val position by rememberPosition(state, player)
    val durations = remember(state.queue) { state.queue.map { it.trackDurationMs } }
    val left = formatListening(remainingMs(durations, state.index, position))
    val tracks = pluralStringResource(R.plurals.track_count, state.queue.size, state.queue.size)
    SmallLine(
        stringResource(R.string.tracks_and_time_left, tracks, left),
        Modifier.padding(start = ScreenMargin, end = ScreenMargin, bottom = 12.dp),
    )
}

/**
 * Takes a row away to either side. Material's own box goes by the speed of the finger as it lifts, and
 * often puts back a row that was swiped slowly. Here, far enough always counts.
 */
@Composable
private fun SwipeToRemove(
    queue: List<MediaItem>,
    enabled: Boolean,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var offset by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableIntStateOf(0) }
    var removed by remember { mutableStateOf(false) }
    val moves = remember { MutatorMutex() }
    val remove by rememberUpdatedState(onRemove)
    val flick = with(LocalDensity.current) { 400.dp.toPx() }

    // When a copy of the track is left in the playlist, it takes over this row.
    LaunchedEffect(queue) {
        if (removed) {
            removed = false
            offset = 0f
        }
    }
    val background = MaterialTheme.colorScheme.background
    Box(
        modifier
            .onSizeChanged { width = it.width }
            .draggable(
                rememberDraggableState { offset += it },
                Orientation.Horizontal,
                enabled = enabled && !removed,
                // Catches a row that is still on its way back.
                onDragStarted = { moves.mutate(MutatePriority.UserInput) { } },
                onDragStopped = { velocity ->
                    moves.mutate {
                        val away = isSwipedAway(offset, width, velocity, flick)
                        animate(offset, if (away) width * offset.sign else 0f) { value, _ -> offset = value }
                        if (away) {
                            removed = true
                            remove()
                        }
                    }
                },
            ),
    ) {
        if (offset != 0f) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(background)
                    .padding(horizontal = ScreenMargin),
                contentAlignment = if (offset > 0) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight,
            ) { SmallLine(stringResource(R.string.remove)) }
        }
        // Hides what is behind: the word Remove, or the rows that a held one passes over.
        Box(
            Modifier
                .graphicsLayer { translationX = offset }
                .background(background),
        ) { content() }
    }
}

/** Far enough, or a quick flick the same way. [velocity] and [flick] are in pixels per second. */
internal fun isSwipedAway(offset: Float, width: Int, velocity: Float, flick: Float): Boolean =
    abs(offset) > width * 0.4f || velocity * offset.sign > flick
