package io.github.sbxdev3d.cimaise.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.AutoPlaylist
import io.github.sbxdev3d.cimaise.data.FilledPlaylist
import io.github.sbxdev3d.cimaise.data.PlaylistEntry
import io.github.sbxdev3d.cimaise.data.PlaylistOnPhone
import io.github.sbxdev3d.cimaise.data.Track

@Composable
fun SavedPlaylistsScreen(
    /** Null until they are read. */
    playlists: List<PlaylistOnPhone>?,
    /** Those that fill themselves. */
    filled: List<FilledPlaylist>,
    onOpen: (Long) -> Unit,
    onOpenFilled: (AutoPlaylist) -> Unit,
    /** Null when nothing is being played. */
    onSaveCurrent: (() -> Unit)?,
    onImport: () -> Unit,
    onBack: () -> Unit,
) {
    Column {
        ScreenHeader(stringResource(R.string.saved_playlists), onBack)
        LazyColumn(contentPadding = PaddingValues(bottom = 28.dp)) {
            if (onSaveCurrent != null) item { ActionRow(R.drawable.ic_add, R.string.save_current, onSaveCurrent) }
            item { ActionRow(R.drawable.ic_import, R.string.import_playlist, onImport) }
            if (playlists == null) return@LazyColumn
            val (favourites, named) = playlists.partition { it.isFavourites }
            items(favourites.filter { it.saved.unordered.isNotEmpty() }, key = { it.id }) { playlist ->
                PlaylistRow(nameOf(playlist), playlist.tracks) { onOpen(playlist.id) }
            }
            items(filled, key = { it.kind.id }) { playlist ->
                PlaylistRow(stringResource(playlist.kind.label), playlist.tracks) { onOpenFilled(playlist.kind) }
            }
            items(named, key = { it.id }) { playlist ->
                PlaylistRow(playlist.name, playlist.tracks) { onOpen(playlist.id) }
            }
            if (playlists.isEmpty()) item { Message(stringResource(R.string.no_saved_playlists)) }
        }
    }
}

@Composable
private fun PlaylistRow(name: String, tracks: List<Track>, onOpen: () -> Unit) {
    LineRow(onClick = onOpen) {
        // Without tracks, no album has this number, and the drawn record is shown.
        Cover(tracks.firstOrNull()?.albumId ?: -1, Modifier.size(44.dp))
        OneLine(name, Modifier.weight(1f))
        SmallLine(pluralStringResource(R.plurals.track_count, tracks.size, tracks.size))
    }
}

@Composable
private fun ActionRow(@DrawableRes icon: Int, @StringRes label: Int, onClick: () -> Unit) {
    LineRow(onClick = onClick) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(22.dp))
        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

@Composable
fun nameOf(playlist: PlaylistOnPhone): String =
    if (playlist.isFavourites) stringResource(R.string.favourite_tracks) else playlist.name

/** What can be done with a named playlist. */
class SavedPlaylistActions(
    val play: (List<Track>, Int) -> Unit,
    val shuffle: (List<Track>) -> Unit,
    val rename: (String) -> Unit,
    val export: () -> Unit,
    val delete: () -> Unit,
    /** The first track takes the place of the second. */
    val move: (PlaylistEntry, PlaylistEntry) -> Unit,
    val remove: (PlaylistEntry) -> Unit,
)

@Composable
fun SavedPlaylistScreen(
    playlist: PlaylistOnPhone,
    playingId: Long?,
    actions: SavedPlaylistActions,
    onBack: () -> Unit,
) {
    val entries = playlist.entries
    Column {
        var menuOpen by remember { mutableStateOf(false) }
        var renaming by rememberSaveable { mutableStateOf(false) }
        ScreenHeader(nameOf(playlist), onBack) {
            val canExport = entries.isNotEmpty()
            if (!playlist.isFavourites || canExport) Box {
                ActionIcon(R.drawable.ic_more, stringResource(R.string.more_actions)) { menuOpen = true }
                PlainMenu(
                    menuOpen,
                    listOfNotNull(
                        (stringResource(R.string.rename) to { renaming = true }).takeUnless { playlist.isFavourites },
                        (stringResource(R.string.export_playlist) to actions.export).takeIf { canExport },
                        (stringResource(R.string.delete) to actions.delete).takeUnless { playlist.isFavourites },
                    ),
                    onDismiss = { menuOpen = false },
                )
            }
        }
        if (renaming) {
            NameDialog(R.string.rename, playlist.name, onDismiss = { renaming = false }, onName = actions.rename)
        }
        Column(Modifier.padding(horizontal = ScreenMargin)) {
            val count = pluralStringResource(R.plurals.track_count, entries.size, entries.size)
            SmallLine("$count, ${formatListening(playlist.tracks.sumOf { it.durationMs })}")
            if (playlist.missing > 0) SmallLine(stringResource(R.string.not_on_phone, playlist.missing))
            if (entries.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(28.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                    TextAction(R.drawable.ic_play, stringResource(R.string.play), { actions.play(playlist.tracks, 0) })
                    TextAction(R.drawable.ic_shuffle, stringResource(R.string.shuffle), { actions.shuffle(playlist.tracks) })
                }
            }
        }
        SavedTracks(playlist, playingId, actions)
    }
}

@Composable
private fun SavedTracks(playlist: PlaylistOnPhone, playingId: Long?, actions: SavedPlaylistActions) {
    val entries = playlist.entries
    val keys = remember(entries) { entries.map { it.saved.id.toString() } }
    val rows = remember(entries) { entries.withIndex().toList() }
    val list = rememberLazyListState()
    val reorder = rememberReorderState(list, keys)
    val move = { from: Int, to: Int -> actions.move(entries[from], entries[to]) }

    LazyColumn(state = list, contentPadding = PaddingValues(bottom = 28.dp)) {
        items(reorder.shown(rows), key = { keys[it.index] }) { (index, entry) ->
            val held = reorder.held == keys[index]
            SwipeToRemove(
                rows = entries,
                enabled = reorder.held == null,
                onRemove = { actions.remove(entry) },
                modifier = if (held) {
                    Modifier.zIndex(1f).graphicsLayer { translationY = reorder.offset }
                } else {
                    Modifier.animateItem()
                },
            ) {
                LineRow(
                    onClick = { actions.play(playlist.tracks, index) },
                    // Swiping and dragging are out of reach for screen readers.
                    actions = rowActions(index, entries.lastIndex, move) { actions.remove(entry) },
                ) {
                    Cover(entry.track.albumId, Modifier.size(44.dp))
                    Column(Modifier.weight(1f)) {
                        TrackTitle(entry.track.title, entry.track.id == playingId)
                        SmallLine(entry.track.artist)
                    }
                    DragHandle(Modifier.reorderHandle(reorder, keys[index], move))
                }
            }
        }
    }
}

/** Asks which playlist to add to, or the name of a new one when there is none yet. */
@Composable
fun SaveDialog(
    playlists: List<PlaylistOnPhone>,
    onAdd: (PlaylistOnPhone) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var naming by rememberSaveable { mutableStateOf(playlists.isEmpty()) }
    if (naming) {
        NameDialog(R.string.new_playlist, "", onDismiss, onCreate)
        return
    }
    PlainDialog(R.string.add_to_saved, onDismiss) {
        LazyColumn {
            item { DialogRow(stringResource(R.string.new_playlist), R.drawable.ic_add) { naming = true } }
            items(playlists, key = { it.id }) { playlist ->
                DialogRow(playlist.name) {
                    onDismiss()
                    onAdd(playlist)
                }
            }
        }
    }
}

@Composable
private fun DialogRow(text: String, @DrawableRes icon: Int? = null, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 52.dp),
    ) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null, Modifier.size(22.dp))
        OneLine(text)
    }
}

@Composable
fun NameDialog(@StringRes title: Int, name: String, onDismiss: () -> Unit, onName: (String) -> Unit) {
    // The name is selected, so that typing replaces it.
    val field = rememberTextFieldState(name, TextRange(0, name.length))
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val typed = field.text.trim().toString()
    val save = {
        if (typed.isNotEmpty()) {
            onDismiss()
            onName(typed)
        }
    }
    val label = stringResource(R.string.playlist_name)
    PlainDialog(title, onDismiss, onConfirm = save.takeIf { typed.isNotEmpty() }) {
        Column {
            BasicTextField(
                state = field,
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onBackground),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.onBackground),
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                onKeyboardAction = { save() },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .semantics { contentDescription = label },
                decorator = { text ->
                    Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.heightIn(min = 48.dp)) {
                        if (field.text.isEmpty()) {
                            Text(
                                label,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        text()
                    }
                },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun PlainDialog(
    @StringRes title: Int,
    onDismiss: () -> Unit,
    onConfirm: (() -> Unit)? = null,
    @StringRes confirm: Int = R.string.save,
    @StringRes dismiss: Int = R.string.cancel,
    content: @Composable () -> Unit,
) {
    val corners = RoundedCornerShape(8.dp)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title), style = MaterialTheme.typography.titleLarge) },
        text = content,
        confirmButton = {
            if (onConfirm != null) {
                TextButton(onConfirm, shape = corners) {
                    Text(stringResource(confirm), style = MaterialTheme.typography.bodyLarge)
                }
            }
        },
        dismissButton = {
            TextButton(onDismiss, shape = corners) {
                Text(stringResource(dismiss), style = MaterialTheme.typography.bodyLarge)
            }
        },
        shape = corners,
        containerColor = MaterialTheme.colorScheme.background,
        titleContentColor = MaterialTheme.colorScheme.onBackground,
        textContentColor = MaterialTheme.colorScheme.onBackground,
        tonalElevation = 0.dp,
    )
}
