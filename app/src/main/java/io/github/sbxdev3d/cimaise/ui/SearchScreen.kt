package io.github.sbxdev3d.cimaise.ui

import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.recalculateWindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.SearchIndex
import io.github.sbxdev3d.cimaise.data.SearchResults
import io.github.sbxdev3d.cimaise.data.Track
import io.github.sbxdev3d.cimaise.data.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What was found, and the query it answers. */
private class Answer(val query: String, val results: SearchResults)

@Composable
fun SearchScreen(
    index: SearchIndex?,
    playingId: Long?,
    onAlbum: (Long) -> Unit,
    onBand: (String) -> Unit,
    onTrack: (Track) -> Unit,
    actions: PlaylistActions,
    onBack: () -> Unit,
) {
    val field = rememberTextFieldState()
    val query = field.text.toString()
    // The last results stay while the next ones are looked for, so the list does not blink.
    val answer by produceState<Answer?>(null, index, query) {
        if (index != null) value = withContext(Dispatchers.Default) { Answer(query, index.search(query)) }
    }
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    LaunchedEffect(answer?.query) { list.scrollToItem(0) }
    // Reading the results puts the keyboard away.
    val dragged by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged) focus.clearFocus() }

    Column(
        Modifier
            .recalculateWindowInsets()
            .imePadding(),
    ) {
        SearchField(field, onBack)
        val found = answer?.results ?: return
        if (found.isEmpty) {
            if (query.isNotBlank()) {
                Message(
                    stringResource(R.string.nothing_found, query.trim()),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            return
        }
        LazyColumn(state = list, contentPadding = PaddingValues(bottom = 28.dp)) {
            if (found.bands.isNotEmpty()) {
                item(key = "bands") { ResultTitle(R.string.bands) }
                items(found.bands, key = { "band ${it.name}" }) { band ->
                    LineRow(onClick = { onBand(band.name) }) {
                        Cover(band.albums.first().id, Modifier.size(44.dp), CircleShape)
                        OneLine(band.name, Modifier.weight(1f))
                        SmallLine(pluralStringResource(R.plurals.album_count, band.albums.size, band.albums.size))
                    }
                }
            }
            if (found.albums.isNotEmpty()) {
                item(key = "albums") { ResultTitle(R.string.albums) }
                items(found.albums, key = { "album ${it.id}" }) { album ->
                    ResultRow(album.id, album.title, album.band, album.tracks, actions, { onAlbum(album.id) })
                }
            }
            if (found.tracks.isNotEmpty()) {
                item(key = "tracks") { ResultTitle(R.string.tracks) }
                items(found.tracks, key = { "track ${it.id}" }) { track ->
                    ResultRow(
                        track.albumId,
                        track.title,
                        track.artist,
                        listOf(track),
                        actions,
                        onClick = { onTrack(track) },
                        isPlaying = track.id == playingId,
                        detail = formatDuration(track.durationMs),
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultTitle(title: Int) = SectionTitle(title, Modifier.padding(top = 20.dp, bottom = 4.dp))

/** An album or a track, with its cover. */
@Composable
fun ResultRow(
    albumId: Long,
    title: String,
    credit: String,
    tracks: List<Track>,
    actions: PlaylistActions,
    onClick: () -> Unit,
    isPlaying: Boolean = false,
    detail: String? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        LineRow(onClick = onClick, onLongClick = { menuOpen = true }) {
            Cover(albumId, Modifier.size(44.dp))
            Column(Modifier.weight(1f)) {
                TrackTitle(title, isPlaying)
                SmallLine(credit)
            }
            if (detail != null) SmallLine(detail)
        }
        PlaylistMenu(menuOpen, tracks, actions, { menuOpen = false }, DpOffset(ScreenMargin, 0.dp))
    }
}

@Composable
private fun SearchField(state: TextFieldState, onBack: () -> Unit) {
    val focus = LocalFocusManager.current
    val field = remember { FocusRequester() }
    // Only on the first visit: coming back from an album shows the results, not the keyboard.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!opened) field.requestFocus()
        opened = true
    }
    val label = stringResource(R.string.search)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 16.dp),
    ) {
        ActionIcon(R.drawable.ic_back, stringResource(R.string.back), onClick = onBack)
        BasicTextField(
            state = state,
            lineLimits = TextFieldLineLimits.SingleLine,
            textStyle = MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onBackground),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.onBackground),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Search,
            ),
            onKeyboardAction = { focus.clearFocus() },
            modifier = Modifier
                .weight(1f)
                .focusRequester(field)
                .semantics { contentDescription = label },
            decorator = { text ->
                Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.heightIn(min = 48.dp)) {
                    if (state.text.isEmpty()) {
                        Text(
                            stringResource(R.string.search_hint),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    text()
                }
            },
        )
        if (state.text.isNotEmpty()) {
            ActionIcon(
                R.drawable.ic_close,
                stringResource(R.string.clear),
                onClick = {
                    state.clearText()
                    field.requestFocus()
                },
            )
        }
    }
    HorizontalDivider(
        Modifier.padding(horizontal = ScreenMargin),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}
