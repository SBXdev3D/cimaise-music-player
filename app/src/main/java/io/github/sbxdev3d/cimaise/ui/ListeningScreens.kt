package io.github.sbxdev3d.cimaise.ui

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.Listening
import io.github.sbxdev3d.cimaise.data.Period
import io.github.sbxdev3d.cimaise.data.Review
import java.text.NumberFormat
import java.time.LocalDate
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private const val TOP_ALBUMS = 8
private const val TOP_BANDS = 5
private const val TOP_TRACKS = 10

/** The listening of a month or a year. */
@Composable
fun ListeningScreen(
    period: Period,
    listening: Listening?,
    firstDay: LocalDate?,
    onPeriod: (Period) -> Unit,
    onAlbum: (Long) -> Unit,
    onBand: (String) -> Unit,
    onReview: (Int) -> Unit,
    playingId: Long?,
    actions: BrowseActions,
    onBack: () -> Unit,
) {
    val today = LocalDate.now()
    Column {
        ScreenHeader(stringResource(R.string.listening), onBack)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier
                .padding(horizontal = ScreenMargin)
                .selectableGroup(),
        ) {
            Choice(R.string.month, !period.isYear) {
                // The last month of that year, or this one.
                if (period.isYear) onPeriod(Period.month(minOf(period.end.minusDays(1), today)))
            }
            Choice(R.string.sort_year, period.isYear) { onPeriod(Period.year(period.start)) }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = ScreenMargin, end = 12.dp),
        ) {
            Text(
                period.name(),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            if (firstDay != null && firstDay < period.start) {
                ActionIcon(R.drawable.ic_earlier, stringResource(R.string.earlier)) { onPeriod(period.previous) }
            }
            // Keeps its place, so that the other one does not move under the finger.
            if (period.end <= today) {
                ActionIcon(R.drawable.ic_later, stringResource(R.string.later)) { onPeriod(period.next) }
            } else {
                Spacer(Modifier.size(48.dp))
            }
        }
        if (listening == null) return
        if (listening.totalMs == 0L) return Message(stringResource(R.string.no_listening))
        val topTracks = listening.tracks.take(TOP_TRACKS)
        LazyColumn(contentPadding = PaddingValues(bottom = 28.dp)) {
            item {
                Text(
                    formatListening(listening.totalMs),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(horizontal = ScreenMargin),
                )
                Chart(listening)
                if (period.isYear) {
                    TextAction(
                        R.drawable.ic_later,
                        stringResource(R.string.review, yearName(period.start.year)),
                        { onReview(period.start.year) },
                        Modifier.padding(start = ScreenMargin, top = 12.dp),
                    )
                }
            }
            if (listening.albums.isNotEmpty()) {
                item {
                    SectionTitle(R.string.top_albums, Modifier.padding(top = 28.dp, bottom = 14.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(horizontal = ScreenMargin),
                    ) {
                        items(listening.albums.take(TOP_ALBUMS), key = { it.item.id }) { (album) ->
                            AlbumTile(album, { onAlbum(album.id) }, actions.playlist, Modifier.width(140.dp))
                        }
                    }
                }
            }
            if (listening.bands.isNotEmpty()) {
                item { SectionTitle(R.string.top_bands, Modifier.padding(top = 28.dp, bottom = 4.dp)) }
                items(listening.bands.take(TOP_BANDS), key = { it.item.name }) { (band, totalMs) ->
                    LineRow(onClick = { onBand(band.name) }) {
                        Cover(band.albums.first().id, Modifier.size(40.dp), CircleShape)
                        OneLine(band.name, Modifier.weight(1f))
                        SmallLine(formatListening(totalMs))
                    }
                }
            }
            if (topTracks.isNotEmpty()) {
                item { SectionTitle(R.string.top_tracks, Modifier.padding(top = 28.dp, bottom = 4.dp)) }
                itemsIndexed(topTracks, key = { _, it -> it.item.id }) { index, (track, _, listens) ->
                    ResultRow(
                        track.albumId,
                        track.title,
                        track.artist,
                        listOf(track),
                        actions.playlist,
                        onClick = { actions.play(topTracks.map { it.item }, index) },
                        isPlaying = track.id == playingId,
                        detail = "${formatNumber(listens)}×",
                    )
                }
            }
        }
    }
}

/** One thin bar for each day of a month, or each month of a year. */
@Composable
private fun Chart(listening: Listening) {
    val locale = LocalConfiguration.current.locales[0]
    val period = listening.period
    val longest = listening.parts.max().coerceAtLeast(1)
    val spoken = listening.parts.withIndex().filter { it.value > 0 }.map { (index, ms) ->
        val name = if (period.isYear) monthName(index + 1, TextStyle.FULL_STANDALONE, locale) else formatNumber(index + 1)
        "$name ${formatListening(ms)}"
    }.joinToString()
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = ScreenMargin, end = ScreenMargin, top = 18.dp)
            .clearAndSetSemantics { contentDescription = spoken },
    ) {
        // A group of bars above each name: a year has one name for each bar, a month one for each week.
        val group = if (period.isYear) 1 else 7
        listening.parts.chunked(group).forEachIndexed { index, bars ->
            Column(Modifier.weight(bars.size.toFloat())) {
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.height(72.dp)) {
                    bars.forEach { ms ->
                        Box(Modifier.weight(1f)) {
                            Box(
                                Modifier
                                    .width(3.dp)
                                    .height((72f * ms / longest).coerceAtLeast(1f).dp)
                                    .background(MaterialTheme.colorScheme.onBackground),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (period.isYear) monthName(index + 1, TextStyle.NARROW_STANDALONE, locale) else formatNumber(index * group + 1),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** What a year of listening was like. */
@Composable
fun ReviewScreen(
    year: Int,
    review: Review?,
    onAlbum: (Long) -> Unit,
    onBand: (String) -> Unit,
    actions: BrowseActions,
    onBack: () -> Unit,
) {
    Column {
        ScreenHeader(stringResource(R.string.review, yearName(year)), onBack)
        if (review == null) return
        val locale = LocalConfiguration.current.locales[0]
        val listening = review.listening
        LazyColumn(contentPadding = PaddingValues(bottom = 28.dp)) {
            listening.albums.firstOrNull()?.let { (album, totalMs) ->
                item {
                    SectionTitle(R.string.album_of_the_year, Modifier.padding(top = 4.dp, bottom = 14.dp))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onAlbum(album.id) }
                            .padding(horizontal = ScreenMargin),
                    ) {
                        Cover(
                            album.id,
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f),
                        )
                        Text(
                            album.title,
                            style = MaterialTheme.typography.headlineMedium,
                            modifier = Modifier.padding(top = 14.dp),
                        )
                        SmallLine(album.band)
                        SmallLine(formatListening(totalMs))
                    }
                }
            }
            listening.bands.firstOrNull()?.let { (band, totalMs) ->
                item {
                    SectionTitle(R.string.band_of_the_year, Modifier.padding(top = 28.dp, bottom = 4.dp))
                    LineRow(onClick = { onBand(band.name) }) {
                        Cover(band.albums.first().id, Modifier.size(40.dp), CircleShape)
                        OneLine(band.name, Modifier.weight(1f))
                        SmallLine(formatListening(totalMs))
                    }
                }
            }
            listening.tracks.firstOrNull()?.let { (track, _, listens) ->
                item {
                    SectionTitle(R.string.track_of_the_year, Modifier.padding(top = 28.dp, bottom = 4.dp))
                    ResultRow(
                        track.albumId,
                        track.title,
                        track.artist,
                        listOf(track),
                        actions.playlist,
                        onClick = { actions.play(listOf(track), 0) },
                        detail = "${formatNumber(listens)}×",
                    )
                }
            }
            item {
                Spacer(Modifier.height(28.dp))
                Fact(R.string.listening_time, formatListening(listening.totalMs))
                Fact(R.string.days_with_music, formatNumber(review.dayCount))
                Fact(R.string.longest_run, formatNumber(review.longestRun))
                Fact(R.string.busiest_month, monthName(review.busiestMonth.value, TextStyle.FULL_STANDALONE, locale))
                Fact(R.string.tracks_played, formatNumber(review.trackCount))
                Fact(R.string.albums_played, formatNumber(review.albumCount))
                // In the first year, every album is new.
                if (review.newAlbumCount < review.albumCount) Fact(R.string.new_albums, formatNumber(review.newAlbumCount))
            }
        }
    }
}

@Composable
private fun Fact(@StringRes name: Int, value: String) = LineRow {
    Text(stringResource(name), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    Text(value, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun formatNumber(number: Int): String =
    NumberFormat.getInstance(LocalConfiguration.current.locales[0]).format(number)

/** Without the separator of thousands. */
@Composable
fun yearName(year: Int): String =
    NumberFormat.getInstance(LocalConfiguration.current.locales[0]).apply { isGroupingUsed = false }.format(year)

/** Some languages have no form of their own for a month alone, and some phones then give a number. */
private fun monthName(month: Int, style: TextStyle, locale: Locale): String {
    val name = Month.of(month).getDisplayName(style, locale)
    return if (name == month.toString()) Month.of(month).getDisplayName(style.asNormal(), locale) else name
}

/** "December 2026" or "2026" */
@Composable
private fun Period.name(): String {
    val locale = LocalConfiguration.current.locales[0]
    if (isYear) return yearName(start.year)
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "LLLLyyyy"), locale)
        .format(start)
        .replaceFirstChar { it.titlecase(locale) }
}
