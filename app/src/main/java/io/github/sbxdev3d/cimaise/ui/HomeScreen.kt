package io.github.sbxdev3d.cimaise.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import io.github.sbxdev3d.cimaise.R
import java.time.LocalDate
import java.time.format.TextStyle

@Composable
fun HomeScreen(
    state: HomeState,
    onAlbum: (Long) -> Unit,
    onBand: (String) -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onShuffle: () -> Unit,
    onBrowse: () -> Unit,
    onListening: () -> Unit,
    yearToReview: Int?,
    onReview: (Int) -> Unit,
    actions: PlaylistActions,
) {
    val hasHistory = state.favouriteAlbums.isNotEmpty()
    LazyColumn(contentPadding = PaddingValues(bottom = 28.dp)) {
        item {
            ScreenHeader(stringResource(R.string.home)) {
                SearchAction(onSearch)
                ActionIcon(R.drawable.ic_settings, stringResource(R.string.settings), onClick = onSettings)
            }
        }
        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                modifier = Modifier.padding(horizontal = ScreenMargin),
            ) {
                TextAction(R.drawable.ic_shuffle, stringResource(R.string.shuffle_everything), onShuffle)
                TextAction(R.drawable.ic_browse, stringResource(R.string.browse), onBrowse)
            }
        }
        item {
            SectionTitle(
                if (hasHistory) R.string.favourite_albums else R.string.recently_added,
                Modifier.padding(top = 12.dp, bottom = 14.dp),
            )
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(horizontal = ScreenMargin),
            ) {
                items(if (hasHistory) state.favouriteAlbums else state.recentAlbums, key = { it.id }) { album ->
                    AlbumTile(album, { onAlbum(album.id) }, actions, Modifier.width(216.dp))
                }
            }
        }
        if (state.favouriteBands.isNotEmpty()) {
            item { SectionTitle(R.string.favourite_bands, Modifier.padding(top = 28.dp, bottom = 4.dp)) }
            items(state.favouriteBands, key = { it.band.name }) { (band, totalMs) ->
                LineRow(onClick = { onBand(band.name) }) {
                    Cover(band.albums.first().id, Modifier.size(40.dp), CircleShape)
                    OneLine(band.name, Modifier.weight(1f))
                    SmallLine(formatListening(totalMs))
                }
            }
        }
        item {
            if (hasHistory) Week(state.weekStart, state.week, onListening) else Message(stringResource(R.string.no_listening_yet))
        }
        if (yearToReview != null) {
            item {
                LineRow(Modifier.padding(top = 16.dp), onClick = { onReview(yearToReview) }) {
                    OneLine(stringResource(R.string.review, yearName(yearToReview)), Modifier.weight(1f))
                    Icon(painterResource(R.drawable.ic_later), contentDescription = null)
                }
            }
        }
        if (state.rediscover.isNotEmpty()) {
            item {
                SectionTitle(R.string.rediscover, Modifier.padding(top = 28.dp, bottom = 14.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(horizontal = ScreenMargin),
                ) {
                    items(state.rediscover, key = { it.id }) { album ->
                        AlbumTile(album, { onAlbum(album.id) }, actions, Modifier.width(140.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Week(start: LocalDate, days: List<Long>, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier
            .padding(top = 16.dp)
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.listening), onClick = onClick)
            .padding(horizontal = ScreenMargin, vertical = 10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.this_week), style = MaterialTheme.typography.titleMedium)
            Text(formatListening(days.sum()), style = MaterialTheme.typography.headlineMedium)
        }
        val locale = LocalConfiguration.current.locales[0]
        val names = days.indices.map { start.plusDays(it.toLong()).dayOfWeek }
        val chart = stringResource(R.string.week_chart)
        val spoken = names.zip(days.map { formatListening(it) }).joinToString(prefix = "$chart: ") { (day, time) ->
            "${day.getDisplayName(TextStyle.FULL_STANDALONE, locale)} $time"
        }
        val longest = days.max().coerceAtLeast(1)
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
        ) {
            days.forEachIndexed { index, ms ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .width(3.dp)
                            .height((56f * ms / longest).coerceAtLeast(1f).dp)
                            .background(MaterialTheme.colorScheme.onBackground),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        names[index].getDisplayName(TextStyle.NARROW_STANDALONE, locale),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
