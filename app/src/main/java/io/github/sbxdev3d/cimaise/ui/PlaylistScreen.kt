package io.github.sbxdev3d.cimaise.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.playback.PlayerConnection
import io.github.sbxdev3d.cimaise.playback.PlayerState
import io.github.sbxdev3d.cimaise.playback.albumId
import io.github.sbxdev3d.cimaise.playback.artist
import io.github.sbxdev3d.cimaise.playback.title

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
                LineRow(onClick = { player.jumpTo(index) }) {
                    Cover(item.albumId, Modifier.size(44.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.title,
                            style = if (index == state.index) {
                                MaterialTheme.typography.titleMedium
                            } else {
                                MaterialTheme.typography.bodyLarge
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        SmallLine(item.artist)
                    }
                    ActionIcon(
                        R.drawable.ic_close,
                        stringResource(R.string.remove_from_playlist, item.title),
                        onClick = { player.remove(index) },
                    )
                }
            }
        }
    }
}
