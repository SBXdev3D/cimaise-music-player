package io.github.sbxdev3d.cimaise.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.Track
import kotlinx.coroutines.delay

private const val NOTICE_MS = 5_000L

/** What a long press on a track or an album offers. */
class PlaylistActions(
    val playNext: (List<Track>) -> Unit,
    val add: (List<Track>) -> Unit,
    val save: (List<Track>) -> Unit,
    /** The favourite tracks, by number. */
    val favourites: Set<Long> = emptySet(),
    val toggleFavourite: (Track) -> Unit = {},
    val moreLike: (Track) -> Unit = {},
    val share: (Track) -> Unit = {},
    val details: (Track) -> Unit = {},
    val delete: (Track) -> Unit = {},
)

/** Opens under the item it is placed in. */
@Composable
fun PlaylistMenu(
    expanded: Boolean,
    tracks: List<Track>,
    actions: PlaylistActions,
    onDismiss: () -> Unit,
    offset: DpOffset = DpOffset.Zero,
) = PlainMenu(
    expanded,
    buildList {
        add(stringResource(R.string.play_next) to { actions.playNext(tracks) })
        add(stringResource(R.string.add_to_playlist) to { actions.add(tracks) })
        add(stringResource(R.string.add_to_saved) to { actions.save(tracks) })
        tracks.singleOrNull()?.let { track ->
            if (!track.isSpoken) add(stringResource(R.string.more_like) to { actions.moreLike(track) })
            val label = if (track.id in actions.favourites) R.string.remove_favourite else R.string.add_favourite
            add(stringResource(label) to { actions.toggleFavourite(track) })
            add(stringResource(R.string.share) to { actions.share(track) })
            add(stringResource(R.string.details) to { actions.details(track) })
            add(stringResource(R.string.delete) to { actions.delete(track) })
        }
    },
    onDismiss,
    offset,
)

/** A list of actions in a thin frame, without the shadow that Android gives to menus. */
@Composable
fun PlainMenu(
    expanded: Boolean,
    actions: List<Pair<String, () -> Unit>>,
    onDismiss: () -> Unit,
    offset: DpOffset = DpOffset.Zero,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        offset = offset,
        shape = CoverShape,
        containerColor = MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        actions.forEach { (label, run) ->
            DropdownMenuItem(
                text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
                onClick = {
                    onDismiss()
                    run()
                },
            )
        }
    }
}

/** Says what has just happened, for a few seconds. */
class Notice(val text: String, val onUndo: (() -> Unit)? = null)

@Composable
fun NoticeBar(notice: Notice?, onDone: () -> Unit) {
    if (notice == null) return
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(notice) {
        // Longer for people who asked their phone for more time.
        delay(
            accessibility?.calculateRecommendedTimeoutMillis(
                NOTICE_MS,
                containsText = true,
                containsControls = notice.onUndo != null,
            ) ?: NOTICE_MS,
        )
        onDone()
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = ScreenMargin),
    ) {
        SmallLine(
            notice.text,
            Modifier
                .weight(1f)
                .padding(vertical = 10.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            // One that explains something is read to its end. The others have a title in them.
            maxLines = if (notice.onUndo == null) 4 else 1,
        )
        if (notice.onUndo != null) {
            TextAction(
                R.drawable.ic_undo,
                stringResource(R.string.undo),
                onClick = {
                    onDone()
                    notice.onUndo()
                },
                Modifier.padding(start = 16.dp),
            )
        }
    }
}
