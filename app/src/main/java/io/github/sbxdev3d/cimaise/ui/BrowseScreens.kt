package io.github.sbxdev3d.cimaise.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.Browse
import io.github.sbxdev3d.cimaise.data.CoverSize
import io.github.sbxdev3d.cimaise.data.FilledPlaylist
import io.github.sbxdev3d.cimaise.data.FolderContent
import io.github.sbxdev3d.cimaise.data.Group
import io.github.sbxdev3d.cimaise.data.Track
import io.github.sbxdev3d.cimaise.data.formatDuration

private enum class BrowseBy(@param:StringRes val label: Int) {
    Genre(R.string.genres),
    Composer(R.string.composers),
    Year(R.string.years),
    Folder(R.string.folders),
}

/** What the screens for browsing do with the music they show. */
class BrowseActions(
    val play: (List<Track>, Int) -> Unit,
    val shuffle: (List<Track>) -> Unit,
    val openFolder: (path: String) -> Unit,
    val playlist: PlaylistActions,
)

/** [browse] is null until the library has been sorted out. */
@Composable
fun BrowseScreen(
    browse: Browse?,
    playingId: Long?,
    onGenre: (String) -> Unit,
    onComposer: (String) -> Unit,
    onYear: (String) -> Unit,
    actions: BrowseActions,
    onBack: () -> Unit,
) {
    var by by rememberSaveable { mutableStateOf(BrowseBy.Genre) }
    Column {
        ScreenHeader(stringResource(R.string.browse), onBack)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier
                .padding(horizontal = ScreenMargin)
                .selectableGroup(),
        ) {
            BrowseBy.entries.forEach { entry -> Choice(entry.label, entry == by) { by = entry } }
        }
        if (browse == null) return
        // Each list keeps its own place.
        key(by) {
            when (by) {
                BrowseBy.Genre -> GroupList(browse.genres, onGenre, hasLetters = true)
                BrowseBy.Composer -> GroupList(browse.composers, onComposer, hasLetters = true)
                BrowseBy.Year -> GroupList(browse.years, onYear, hasLetters = false)
                BrowseBy.Folder -> FolderList(remember(browse) { browse.folder("") }, playingId, actions)
            }
        }
    }
}

/** The chosen one is told by its weight, as in the bar at the bottom. */
@Composable
fun Choice(@StringRes label: Int, selected: Boolean, onSelect: () -> Unit) {
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .selectable(selected, role = Role.Tab, onClick = onSelect)
            .heightIn(min = 48.dp),
    ) {
        Text(
            stringResource(label),
            style = if (selected) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
            color = with(MaterialTheme.colorScheme) { if (selected) onBackground else onSurfaceVariant },
        )
    }
}

@Composable
private fun GroupList(groups: List<Group>, onOpen: (String) -> Unit, hasLetters: Boolean) {
    if (groups.isEmpty()) return Message(stringResource(R.string.not_in_files))
    val list = rememberLazyListState()
    Box {
        LazyColumn(state = list, contentPadding = PaddingValues(bottom = 28.dp)) {
            items(groups, key = { it.name }) { group ->
                LineRow(onClick = { onOpen(group.name) }) {
                    Cover(group.albums.first().id, Modifier.size(40.dp))
                    OneLine(group.name, Modifier.weight(1f))
                    SmallLine(pluralStringResource(R.plurals.album_count, group.albums.size, group.albums.size))
                }
            }
        }
        val names = remember(groups, hasLetters) { if (hasLetters) groups.map { it.name } else emptyList() }
        LetterRail(rememberLetters(names), list::scrollToItem, Modifier.align(Alignment.CenterEnd))
    }
}

/** The albums of a genre, a composer or a year. */
@Composable
fun GroupScreen(
    group: Group,
    coverSize: CoverSize,
    onCoverSize: (CoverSize) -> Unit,
    onAlbum: (Long) -> Unit,
    actions: BrowseActions,
    onBack: () -> Unit,
) {
    Column {
        ScreenHeader(group.name, onBack)
        PlayRow(group.tracks, actions)
        AlbumsBar(group.albums.size, coverSize, onCoverSize)
        AlbumGrid(group.albums, coverSize, onCoverSize, onAlbum, actions.playlist)
    }
}

@Composable
fun FolderScreen(content: FolderContent, playingId: Long?, actions: BrowseActions, onBack: () -> Unit) {
    Column {
        ScreenHeader(content.name, onBack)
        PlayRow(content.allTracks, actions)
        FolderList(content, playingId, actions)
    }
}

/** A playlist that fills itself. */
@Composable
fun AutoPlaylistScreen(playlist: FilledPlaylist, playingId: Long?, actions: BrowseActions, onBack: () -> Unit) {
    val tracks = playlist.tracks
    Column {
        ScreenHeader(stringResource(playlist.kind.label), onBack)
        SmallLine(
            "${pluralStringResource(R.plurals.track_count, tracks.size, tracks.size)}, ${formatListening(tracks.sumOf { it.durationMs })}",
            Modifier.padding(horizontal = ScreenMargin),
        )
        PlayRow(tracks, actions)
        LazyColumn(contentPadding = PaddingValues(bottom = 28.dp)) { trackRows(tracks, playingId, actions) }
    }
}

@Composable
private fun PlayRow(tracks: List<Track>, actions: BrowseActions) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(28.dp),
        modifier = Modifier.padding(horizontal = ScreenMargin),
    ) {
        TextAction(R.drawable.ic_play, stringResource(R.string.play), { actions.play(tracks, 0) })
        TextAction(R.drawable.ic_shuffle, stringResource(R.string.shuffle), { actions.shuffle(tracks) })
    }
}

/** The folders inside this one, then its own tracks. */
@Composable
private fun FolderList(content: FolderContent, playingId: Long?, actions: BrowseActions) {
    LazyColumn(contentPadding = PaddingValues(bottom = 28.dp)) {
        items(content.folders, key = { "folder ${it.name}" }) { folder ->
            val path = if (content.path.isEmpty()) folder.name else "${content.path}/${folder.name}"
            LineRow(onClick = { actions.openFolder(path) }) {
                Icon(painterResource(R.drawable.ic_folder), contentDescription = null)
                OneLine(folder.name, Modifier.weight(1f))
                SmallLine(pluralStringResource(R.plurals.track_count, folder.trackCount, folder.trackCount))
            }
        }
        trackRows(content.tracks, playingId, actions)
    }
}

private fun LazyListScope.trackRows(tracks: List<Track>, playingId: Long?, actions: BrowseActions) =
    itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
        ResultRow(
            track.albumId,
            track.title,
            track.artist,
            listOf(track),
            actions.playlist,
            onClick = { actions.play(tracks, index) },
            isPlaying = track.id == playingId,
            detail = formatDuration(track.durationMs),
        )
    }
