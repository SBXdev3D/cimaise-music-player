package io.github.sbxdev3d.cimaise.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.Album
import io.github.sbxdev3d.cimaise.data.AlbumSort
import io.github.sbxdev3d.cimaise.data.Band
import io.github.sbxdev3d.cimaise.data.BandSort
import io.github.sbxdev3d.cimaise.data.CoverSize
import io.github.sbxdev3d.cimaise.data.Track
import io.github.sbxdev3d.cimaise.data.formatDuration
import io.github.sbxdev3d.cimaise.data.sortedBy

@Composable
fun AlbumsScreen(
    albums: List<Album>,
    sort: AlbumSort,
    onSort: (AlbumSort) -> Unit,
    coverSize: CoverSize,
    onCoverSize: (CoverSize) -> Unit,
    onAlbum: (Long) -> Unit,
    onSearch: () -> Unit,
    actions: PlaylistActions,
) {
    val sorted = remember(albums, sort) { albums.sortedBy(sort) }
    Column {
        ScreenHeader(stringResource(R.string.albums)) { SearchAction(onSearch) }
        AlbumsBar(albums.size, coverSize, onCoverSize) {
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
                AlbumGrid(sorted, coverSize, onCoverSize, onAlbum, actions, grid)
                LetterRail(rememberLetters(names), grid::scrollToItem, Modifier.align(Alignment.CenterEnd))
            }
        }
    }
}

/** How many albums there are, and how they are shown. */
@Composable
fun AlbumsBar(
    count: Int,
    coverSize: CoverSize,
    onCoverSize: (CoverSize) -> Unit,
    sort: @Composable () -> Unit = {},
) {
    // With large text, the count gets a line of its own.
    FlowRow(
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenMargin),
    ) {
        SmallLine(pluralStringResource(R.plurals.album_count, count, count))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoverSizeAction(coverSize, onCoverSize)
            sort()
        }
    }
    HorizontalDivider(
        Modifier.padding(horizontal = ScreenMargin),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun CoverSizeAction(size: CoverSize, onSize: (CoverSize) -> Unit) {
    val (icon, name) = when (size) {
        CoverSize.List -> R.drawable.ic_covers_list to R.string.cover_size_list
        CoverSize.Small -> R.drawable.ic_covers_small to R.string.cover_size_small
        CoverSize.Medium -> R.drawable.ic_covers_medium to R.string.cover_size_medium
        CoverSize.Large -> R.drawable.ic_covers_large to R.string.cover_size_large
    }
    ActionIcon(icon, stringResource(R.string.cover_size), iconSize = 18.dp, state = stringResource(name)) {
        onSize(size.next())
    }
}

/** As many covers in a row as [size] asks for. A phone held sideways has room for more. */
private data class CoverCells(val size: CoverSize) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val gap = 16.dp.roundToPx()
        val medium = ((availableSize + gap) / (150.dp.roundToPx() + gap)).coerceAtLeast(2)
        return with(GridCells.Fixed(size.columns(medium))) { calculateCrossAxisCellSizes(availableSize, spacing) }
    }
}

/** Two fingers moving apart or together. One finger is left to the scrolling and the taps underneath. */
private fun Modifier.onPinch(onStep: (bigger: Boolean) -> Unit): Modifier = composed {
    val step by rememberUpdatedState(onStep)
    pointerInput(Unit) {
        awaitEachGesture {
            var zoom = 1f
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } > 1) {
                    zoom *= event.calculateZoom()
                    event.changes.forEach { it.consume() }
                    if (zoom > 1.3f || zoom < 1 / 1.3f) {
                        step(zoom > 1f)
                        zoom = 1f
                    }
                }
            } while (event.changes.any { it.pressed })
        }
    }
}

@Composable
fun AlbumGrid(
    albums: List<Album>,
    coverSize: CoverSize,
    onCoverSize: (CoverSize) -> Unit,
    onAlbum: (Long) -> Unit,
    actions: PlaylistActions,
    state: LazyGridState = rememberLazyGridState(),
) {
    // Small covers go without their names, like pictures on a wall.
    val showText = coverSize != CoverSize.Small
    // The lines of the list bring their own margins and gaps.
    val isList = coverSize == CoverSize.List
    val margin = if (isList) 0.dp else ScreenMargin
    val gaps = when (coverSize) {
        CoverSize.List -> DpSize.Zero
        CoverSize.Small -> DpSize(8.dp, 8.dp)
        else -> DpSize(16.dp, 24.dp)
    }
    LazyVerticalGrid(
        state = state,
        columns = CoverCells(coverSize),
        modifier = Modifier.onPinch { bigger -> onCoverSize(coverSize.step(bigger)) },
        horizontalArrangement = Arrangement.spacedBy(gaps.width),
        verticalArrangement = Arrangement.spacedBy(gaps.height),
        contentPadding = PaddingValues(start = margin, end = margin, top = if (isList) 0.dp else 20.dp, bottom = 28.dp),
    ) {
        items(albums, key = { it.id }) { album ->
            if (isList) {
                AlbumLine(album, { onAlbum(album.id) }, actions)
            } else {
                AlbumTile(album, { onAlbum(album.id) }, actions, showText = showText)
            }
        }
    }
}

@Composable
private fun AlbumLine(album: Album, onClick: () -> Unit, actions: PlaylistActions) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        LineRow(onClick = onClick, onLongClick = { menuOpen = true }) {
            Cover(album.id, Modifier.size(48.dp))
            Column(
                Modifier
                    .weight(1f)
                    .padding(vertical = 6.dp),
            ) {
                OneLine(album.title)
                SmallLine(album.band)
            }
            if (album.year > 0) SmallLine(album.year.toString())
        }
        PlaylistMenu(
            menuOpen,
            album.tracks,
            actions,
            onDismiss = { menuOpen = false },
            offset = DpOffset(ScreenMargin, 0.dp),
        )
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
fun BandScreen(
    band: Band,
    sort: BandSort,
    onSort: (BandSort) -> Unit,
    coverSize: CoverSize,
    onCoverSize: (CoverSize) -> Unit,
    onAlbum: (Long) -> Unit,
    actions: PlaylistActions,
    onBack: () -> Unit,
) {
    Column {
        ScreenHeader(band.name, onBack)
        AlbumsBar(band.albums.size, coverSize, onCoverSize) {
            // One album has no order.
            if (band.albums.size > 1) {
                TextAction(
                    R.drawable.ic_sort,
                    stringResource(if (sort == BandSort.Year) R.string.sort_year else R.string.sort_title),
                    onClick = { onSort(BandSort.entries[(sort.ordinal + 1) % BandSort.entries.size]) },
                )
            }
        }
        key(sort) {
            AlbumGrid(remember(band, sort) { band.albums.sortedBy(sort) }, coverSize, onCoverSize, onAlbum, actions)
        }
    }
}

@Composable
fun AlbumScreen(
    album: Album,
    playingId: Long?,
    /** The chapter where a book was left, or null. */
    goOnFrom: Int?,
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
                FlowRow(horizontalArrangement = Arrangement.spacedBy(28.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                    if (goOnFrom != null) {
                        TextAction(R.drawable.ic_resume, stringResource(R.string.resume), { onPlay(album.tracks, goOnFrom) })
                    }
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
