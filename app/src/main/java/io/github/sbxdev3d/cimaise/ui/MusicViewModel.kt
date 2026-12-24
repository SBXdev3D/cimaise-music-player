package io.github.sbxdev3d.cimaise.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.sbxdev3d.cimaise.CimaiseApp
import io.github.sbxdev3d.cimaise.data.Album
import io.github.sbxdev3d.cimaise.data.AlbumSort
import io.github.sbxdev3d.cimaise.data.Band
import io.github.sbxdev3d.cimaise.data.Library
import io.github.sbxdev3d.cimaise.data.SearchIndex
import io.github.sbxdev3d.cimaise.data.dailyTotals
import io.github.sbxdev3d.cimaise.data.weekStart
import io.github.sbxdev3d.cimaise.playback.PlayerConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale

data class BandListening(val band: Band, val totalMs: Long)

data class HomeState(
    val favouriteAlbums: List<Album> = emptyList(),
    val favouriteBands: List<BandListening> = emptyList(),
    val recentAlbums: List<Album> = emptyList(),
    val weekStart: LocalDate = LocalDate.now(),
    val week: List<Long> = List(7) { 0L },
)

class MusicViewModel(app: Application) : AndroidViewModel(app) {

    private val cimaise = app as CimaiseApp
    val settings = cimaise.settings
    val player = PlayerConnection(app)

    /** Null until the first scan has finished. */
    private val _library = MutableStateFlow<Library?>(null)
    val library: StateFlow<Library?> = _library

    /** Prepared when the search opens, then kept up to date until it closes. */
    val searchIndex: StateFlow<SearchIndex?> = _library
        .map { it?.let(::SearchIndex) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val albumSort = MutableStateFlow(AlbumSort.Recent)

    private val currentWeek = MutableStateFlow(thisWeek())
    private var scan: Job? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    private val week = currentWeek.flatMapLatest { start ->
        val zone = ZoneId.systemDefault()
        cimaise.plays.since(start.atStartOfDay(zone).toInstant().toEpochMilli())
            .map { start to dailyTotals(it, start, zone) }
    }

    val home: StateFlow<HomeState> = combine(
        _library,
        cimaise.plays.topAlbums(limit = 20),
        cimaise.plays.topBands(limit = 20),
        week,
    ) { library, albums, bands, (start, days) ->
        val music = library ?: Library()
        HomeState(
            // Music can be deleted from the phone after it was played, so missing entries are skipped.
            favouriteAlbums = albums.mapNotNull { music.album(it.albumId) }.take(8),
            favouriteBands = bands.mapNotNull { played ->
                music.band(played.band)?.let { BandListening(it, played.totalMs) }
            }.take(5),
            recentAlbums = music.albums.take(8),
            weekStart = start,
            week = days,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    /** Reads the library again. Called each time the app comes to the front. */
    fun refresh() {
        currentWeek.value = thisWeek()
        scan?.cancel()
        scan = viewModelScope.launch {
            _library.value = cimaise.library.load(settings.minSeconds.value * 1000L)
        }
    }

    fun setMinSeconds(seconds: Int) {
        settings.setMinSeconds(seconds)
        refresh()
    }

    override fun onCleared() = player.release()

    private fun thisWeek() = weekStart(LocalDate.now(), WeekFields.of(Locale.getDefault()).firstDayOfWeek)
}
