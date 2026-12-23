package io.github.sbxdev3d.cimaise.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.playback.PlayerConnection
import io.github.sbxdev3d.cimaise.playback.PlayerState
import io.github.sbxdev3d.cimaise.playback.albumId

@Composable
fun PlaylistScreen(state: PlayerState, player: PlayerConnection) {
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
        // Opens on the track being played.
        LazyColumn(
            state = rememberLazyListState(initialFirstVisibleItemIndex = state.index),
            contentPadding = PaddingValues(bottom = 28.dp),
        ) {
            // The same track can be in the playlist twice, so its position is its identity.
            itemsIndexed(state.queue) { index, item ->
                val title = item.mediaMetadata.title?.toString().orEmpty()
                LineRow(onClick = { player.jumpTo(index) }) {
                    Cover(item.albumId, Modifier.size(44.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            title,
                            style = if (index == state.index) {
                                MaterialTheme.typography.titleMedium
                            } else {
                                MaterialTheme.typography.bodyLarge
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        SmallLine(item.mediaMetadata.artist?.toString().orEmpty())
                    }
                    ActionIcon(
                        R.drawable.ic_close,
                        stringResource(R.string.remove_from_playlist, title),
                        onClick = { player.remove(index) },
                    )
                }
            }
        }
    }
}

/** Always visible above the navigation while something is in the playlist. */
@Composable
fun MiniPlayer(state: PlayerState, player: PlayerConnection, onClick: () -> Unit) {
    val item = state.current ?: return
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .height(68.dp)
            .padding(start = ScreenMargin, end = 12.dp),
    ) {
        Cover(item.albumId, Modifier.size(44.dp))
        Column(Modifier.weight(1f)) {
            OneLine(item.mediaMetadata.title?.toString().orEmpty())
            SmallLine(item.mediaMetadata.artist?.toString().orEmpty())
        }
        Row {
            ActionIcon(
                if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                stringResource(if (state.isPlaying) R.string.pause else R.string.play),
                player::togglePlay,
            )
            ActionIcon(R.drawable.ic_next, stringResource(R.string.next_track), player::next)
        }
    }
}
