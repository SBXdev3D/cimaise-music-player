package io.github.sbxdev3d.cimaise.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.Album
import io.github.sbxdev3d.cimaise.data.AlbumSort
import io.github.sbxdev3d.cimaise.data.Band
import io.github.sbxdev3d.cimaise.data.Track
import io.github.sbxdev3d.cimaise.data.formatDuration
import io.github.sbxdev3d.cimaise.data.formatListening
import io.github.sbxdev3d.cimaise.data.sortedBy

@Composable
fun AlbumsScreen(
    albums: List<Album>,
    sort: AlbumSort,
    onSort: (AlbumSort) -> Unit,
    onAlbum: (Long) -> Unit,
    onSearch: () -> Unit,
    actions: PlaylistActions,
) {
    val sorted = remember(albums, sort) { albums.sortedBy(sort) }
    Column {
        ScreenHeader(stringResource(R.string.albums)) { SearchAction(onSearch) }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScreenMargin),
        ) {
            SmallLine(pluralStringResource(R.plurals.album_count, albums.size, albums.size))
            val label = when (sort) {
                AlbumSort.Recent -> R.string.sort_recent
                AlbumSort.Title -> R.string.sort_title
                AlbumSort.Band -> R.string.sort_band
            }
            TextAction(
                R.drawable.ic_sort,
                stringResource(label),
                onClick = { onSort(AlbumSort.entries[(sort.ordinal + 1) % AlbumSort.entries.size]) },
            )
        }
        HorizontalDivider(
            Modifier.padding(horizontal = ScreenMargin),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        // A new order starts from the top instead of following the album that was on screen.
        key(sort) {
            val names = remember(sorted) {
                when (sort) {
                    AlbumSort.Recent -> emptyList()
                    AlbumSort.Title -> sorted.map { it.title }
                    AlbumSort.Band -> sorted.map { it.band }
                }
            }
            val grid = rememberLazyGridState()
            Box {
                AlbumGrid(sorted, onAlbum, actions, grid)
                LetterRail(rememberLetters(names), grid::scrollToItem, Modifier.align(Alignment.CenterEnd))
            }
        }
    }
}

@Composable
private fun AlbumGrid(
    albums: List<Album>,
    onAlbum: (Long) -> Unit,
    actions: PlaylistActions,
    state: LazyGridState = rememberLazyGridState(),
) {
    LazyVerticalGrid(
        state = state,
        columns = GridCells.Adaptive(minSize = 150.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        contentPadding = PaddingValues(start = ScreenMargin, end = ScreenMargin, top = 20.dp, bottom = 28.dp),
    ) {
        items(albums, key = { it.id }) { album -> AlbumTile(album, { onAlbum(album.id) }, actions) }
    }
}

@Composable
fun BandsScreen(bands: List<Band>, onBand: (String) -> Unit, onSearch: () -> Unit) {
    val list = rememberLazyListState()
    Column {
        ScreenHeader(stringResource(R.string.bands)) { SearchAction(onSearch) }
        Box {
            LazyColumn(state = list, contentPadding = PaddingValues(bottom = 28.dp)) {
                items(bands, key = { it.name }) { band ->
                    LineRow(onClick = { onBand(band.name) }) {
                        Cover(band.albums.first().id, Modifier.size(40.dp), CircleShape)
                        OneLine(band.name, Modifier.weight(1f))
                        SmallLine(pluralStringResource(R.plurals.album_count, band.albums.size, band.albums.size))
                    }
                }
            }
            val letters = rememberLetters(remember(bands) { bands.map { it.name } })
            LetterRail(letters, list::scrollToItem, Modifier.align(Alignment.CenterEnd))
        }
    }
}

@Composable
fun BandScreen(band: Band, onAlbum: (Long) -> Unit, actions: PlaylistActions, onBack: () -> Unit) {
    Column {
        ScreenHeader(band.name, onBack)
        AlbumGrid(band.albums, onAlbum, actions)
    }
}

@Composable
fun AlbumScreen(
    album: Album,
    playingId: Long?,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    actions: PlaylistActions,
    onBack: () -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(bottom = 28.dp)) {
        item {
            Row(Modifier.padding(start = 12.dp, top = 16.dp)) {
                ActionIcon(R.drawable.ic_back, stringResource(R.string.back), onClick = onBack)
            }
            Column(Modifier.padding(horizontal = ScreenMargin)) {
                Cover(
                    album.id,
                    Modifier
                        .padding(top = 8.dp)
                        .widthIn(max = 400.dp)
                        .fillMaxWidth()
                        .aspectRatio(1f),
                )
                Text(
                    album.title,
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(top = 20.dp),
                )
                Text(album.band, style = MaterialTheme.typography.bodyLarge)
                val tracks = pluralStringResource(R.plurals.track_count, album.tracks.size, album.tracks.size)
                SmallLine(
                    listOfNotNull(album.year.takeIf { it > 0 }?.toString(), tracks, formatListening(album.durationMs))
                        .joinToString(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                    TextAction(R.drawable.ic_play, stringResource(R.string.play), { onPlay(album.tracks, 0) })
                    TextAction(
                        R.drawable.ic_shuffle,
                        stringResource(R.string.shuffle),
                        { onShuffle(album.tracks) },
                    )
                }
            }
        }
        itemsIndexed(album.tracks, key = { _, track -> track.id }) { index, track ->
            if (album.hasSeveralDiscs && track.disc > 0 && track.disc != album.tracks.getOrNull(index - 1)?.disc) {
                Text(
                    stringResource(R.string.disc, track.disc),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .padding(start = ScreenMargin, end = ScreenMargin, top = 20.dp, bottom = 4.dp)
                        .semantics { heading() },
                )
            }
            var menuOpen by remember { mutableStateOf(false) }
            LineRow(onClick = { onPlay(album.tracks, index) }, onLongClick = { menuOpen = true }) {
                SmallLine(
                    track.numberOnDisc.takeIf { it > 0 }?.toString().orEmpty(),
                    Modifier.widthIn(min = 20.dp),
                )
                Column(Modifier.weight(1f)) {
                    TrackTitle(track.title, track.id == playingId, maxLines = Int.MAX_VALUE)
                    if (track.artist != album.band) SmallLine(track.artist)
                }
                SmallLine(formatDuration(track.durationMs))
            }
            Box {
                PlaylistMenu(
                    menuOpen,
                    listOf(track),
                    actions,
                    onDismiss = { menuOpen = false },
                    offset = DpOffset(ScreenMargin, 0.dp),
                )
            }
        }
    }
}
