package io.github.sbxdev3d.cimaise.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.LyricLine
import io.github.sbxdev3d.cimaise.data.Lyrics
import io.github.sbxdev3d.cimaise.playback.PlayerConnection
import io.github.sbxdev3d.cimaise.playback.PlayerState
import kotlinx.coroutines.delay

/** How long the lyrics stay where a finger has left them, before they follow the music again. */
private const val READING_MS = 4_000L

/** Lyrics with timings follow the music, and a tap on a line goes to it. The others are only read. */
@Composable
fun LyricsView(lyrics: Lyrics, state: PlayerState, player: PlayerConnection, modifier: Modifier = Modifier) {
    val position = rememberPosition(state, player)
    val current by remember(lyrics, position) { derivedStateOf { lyrics.linesAt(position.value) } }
    val list = remember(lyrics) { LazyListState() }

    BoxWithConstraints(modifier) {
        if (lyrics.isTimed) Follow(list, current.first.takeUnless { current.isEmpty() } ?: 0, constraints.maxHeight / 3)
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(vertical = 4.dp),
            // Otherwise a swipe down closes the player.
            userScrollEnabled = list.canScrollForward || list.canScrollBackward,
            modifier = Modifier
                .fillMaxSize()
                .fadingEdges(list),
        ) {
            itemsIndexed(lyrics.lines) { index, line ->
                if (line.atMs == null) {
                    Text(line.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 4.dp))
                } else {
                    TimedLine(line, isCurrent = index in current, onClick = { player.seekTo(line.atMs) })
                }
            }
        }
    }
}

/** Keeps the line being sung [top] pixels under the edge, except while someone reads elsewhere. */
@Composable
private fun Follow(list: LazyListState, line: Int, top: Int) {
    val dragged by list.interactionSource.collectIsDraggedAsState()
    var reading by remember(list) { mutableStateOf(false) }
    LaunchedEffect(list, dragged) {
        if (dragged) {
            reading = true
        } else if (reading) {
            delay(READING_MS)
            reading = false
        }
    }
    var placed by remember(list) { mutableStateOf(false) }
    LaunchedEffect(list, line, top, reading) {
        if (reading) return@LaunchedEffect
        if (placed) list.animateScrollToItem(line, -top) else list.scrollToItem(line, -top)
        placed = true
    }
}

@Composable
private fun TimedLine(line: LyricLine, isCurrent: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Text(
        line.text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
        color = if (isCurrent) colors.onBackground else colors.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (line.text.isEmpty()) {
                    Modifier
                } else {
                    Modifier
                        .clickable(onClickLabel = stringResource(R.string.play_from_here), onClick = onClick)
                        .semantics { selected = isCurrent }
                },
            )
            .heightIn(min = 48.dp)
            .wrapContentHeight(Alignment.CenterVertically)
            .padding(vertical = 6.dp),
    )
}

/** Lines that go on beyond an edge fade out there. */
private fun Modifier.fadingEdges(list: LazyListState) = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(
                0f to if (list.canScrollBackward) Color.Transparent else Color.Black,
                0.12f to Color.Black,
                0.88f to Color.Black,
                1f to if (list.canScrollForward) Color.Transparent else Color.Black,
            ),
            blendMode = BlendMode.DstIn,
        )
    }
