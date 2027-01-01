package io.github.sbxdev3d.cimaise.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.sbxdev3d.cimaise.CimaiseApp
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.Album
import io.github.sbxdev3d.cimaise.data.AlbumSort
import io.github.sbxdev3d.cimaise.data.AutoBackupState
import io.github.sbxdev3d.cimaise.data.Band
import io.github.sbxdev3d.cimaise.data.BandSort
import io.github.sbxdev3d.cimaise.data.Browse
import io.github.sbxdev3d.cimaise.data.FilledPlaylist
import io.github.sbxdev3d.cimaise.data.Folder
import io.github.sbxdev3d.cimaise.data.KeptPosition
import io.github.sbxdev3d.cimaise.data.Library
import io.github.sbxdev3d.cimaise.data.Listening
import io.github.sbxdev3d.cimaise.data.Lyrics
import io.github.sbxdev3d.cimaise.data.MAX_TRACKS
import io.github.sbxdev3d.cimaise.data.Measuring
import io.github.sbxdev3d.cimaise.data.MeasuringJob
import io.github.sbxdev3d.cimaise.data.Music
import io.github.sbxdev3d.cimaise.data.Period
import io.github.sbxdev3d.cimaise.data.PlayedTrack
import io.github.sbxdev3d.cimaise.data.PlaylistDao
import io.github.sbxdev3d.cimaise.data.PlaylistEntry
import io.github.sbxdev3d.cimaise.data.PlaylistOnPhone
import io.github.sbxdev3d.cimaise.data.Review
import io.github.sbxdev3d.cimaise.data.SearchIndex
import io.github.sbxdev3d.cimaise.data.SoundSettings
import io.github.sbxdev3d.cimaise.data.Track
import io.github.sbxdev3d.cimaise.data.TrackDetails
import io.github.sbxdev3d.cimaise.data.TrackFiles
import io.github.sbxdev3d.cimaise.data.TrackFinder
import io.github.sbxdev3d.cimaise.data.VoiceRequest
import io.github.sbxdev3d.cimaise.data.albumsLastPlayed
import io.github.sbxdev3d.cimaise.data.autoPlaylists
import io.github.sbxdev3d.cimaise.data.dailyTotals
import io.github.sbxdev3d.cimaise.data.listening
import io.github.sbxdev3d.cimaise.data.moreLike
import io.github.sbxdev3d.cimaise.data.rediscover
import io.github.sbxdev3d.cimaise.data.review
import io.github.sbxdev3d.cimaise.data.reviewYear
import io.github.sbxdev3d.cimaise.data.sortedByName
import io.github.sbxdev3d.cimaise.data.weekStart
import io.github.sbxdev3d.cimaise.playback.OpenedFiles
import io.github.sbxdev3d.cimaise.playback.PlayerConnection
import io.github.sbxdev3d.cimaise.playback.readCatalogue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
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
    val rediscover: List<Album> = emptyList(),
)

/** A text to show once, by its number in the resources. */
class UiMessage(val text: Int, vararg val details: Any)

/** [confirmed] is for the versions of Android where the app asks. */
data class TrackToDelete(val track: Track, val confirmed: Boolean = false)

/** [lyrics] is null when the track has none. */
data class TrackLyrics(val mediaId: String, val lyrics: Lyrics?)

private const val OPEN_TIMEOUT_MS = 10_000L

/** An hour. */
private const val MIN_REVIEW_MS = 3_600_000L

class MusicViewModel(app: Application) : AndroidViewModel(app) {

    private val cimaise = app as CimaiseApp
    val settings = cimaise.settings
    val volume = cimaise.volume
    val player = PlayerConnection(app)

    /** Null until the first scan has finished. */
    private val _library = MutableStateFlow<Library?>(null)
    val library: StateFlow<Library?> = _library

    /** Every track on the phone, or null until the first scan has finished. */
    private val tracks = MutableStateFlow<List<Track>?>(null)

    private val _folders = MutableStateFlow(emptyList<Folder>())
    val folders: StateFlow<List<Folder>> = _folders

    /** Prepared when the search opens, then kept up to date until it closes. */
    val searchIndex: StateFlow<SearchIndex?> = _library
        .map { it?.let(::SearchIndex) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Prepared when the screen for browsing opens. */
    val browse: StateFlow<Browse?> = _library
        .map { it?.let(::Browse) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val bandSort = MutableStateFlow(BandSort.Year)
    val albumSort = MutableStateFlow(AlbumSort.Recent)

    private val currentWeek = MutableStateFlow(thisWeek())
    private val today = MutableStateFlow(LocalDate.now())
    private var scan: Job? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    private val week = currentWeek.flatMapLatest { start ->
        val zone = ZoneId.systemDefault()
        cimaise.plays.since(start.atStartOfDay(zone).toInstant().toEpochMilli())
            .map { start to dailyTotals(it, start, zone) }
    }

    private val rediscovered = combine(_library, cimaise.plays.albumListens(), today) { library, listens, day ->
        rediscover(library?.albums.orEmpty(), listens, System.currentTimeMillis(), day.toEpochDay())
    }.flowOn(Dispatchers.Default)

    val lastPlayed: StateFlow<Map<Long, Long>> = cimaise.plays.albumsLastPlayed()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val home: StateFlow<HomeState> = combine(
        _library,
        cimaise.plays.topAlbums(limit = 20),
        cimaise.plays.topBands(limit = 20),
        week,
        rediscovered,
    ) { library, albums, bands, (start, days), rediscovered ->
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
            rediscover = rediscovered,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    /** The month or year on the listening screen. */
    val period = MutableStateFlow(Period.month(LocalDate.now()))

    /** Null while it is being computed. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val listening: StateFlow<Listening?> = period.flatMapLatest { period ->
        val zone = ZoneId.systemDefault()
        combine(_library.filterNotNull(), cimaise.plays.between(period.startMs(zone), period.endMs(zone))) { library, plays ->
            listening(period, plays, library, zone)
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The day of the first listen, or null before it. */
    val firstDay: StateFlow<LocalDate?> = cimaise.plays.first()
        .map { first -> first?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun review(year: Period): Flow<Review?> {
        val zone = ZoneId.systemDefault()
        return combine(
            _library.filterNotNull(),
            cimaise.plays.between(year.startMs(zone), year.endMs(zone)),
            cimaise.plays.firstListens(),
        ) { library, plays, first -> review(year, plays, first, library, zone) }.flowOn(Dispatchers.Default)
    }

    /** The year whose review Home proposes, when there is enough to tell. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val yearToReview: StateFlow<Int?> = today.flatMapLatest { day ->
        val year = reviewYear(day) ?: return@flatMapLatest flowOf(null)
        val zone = ZoneId.systemDefault()
        cimaise.plays.between(year.startMs(zone), year.endMs(zone))
            .map { plays -> year.start.year.takeIf { plays.sumOf { it.listenedMs } >= MIN_REVIEW_MS } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Reads the library again. */
    fun refresh() {
        currentWeek.value = thisWeek()
        today.value = LocalDate.now()
        scan?.cancel()
        scan = viewModelScope.launch {
            load()
        }
    }

    /** Keeps the library up to date for as long as the app is in front. */
    suspend fun followChanges() {
        refresh()
        cimaise.scope.launch { if (!cimaise.autoBackup.saveIfDue()) say(R.string.backup_failed) }
        cimaise.library.changes().collect {
            // Files often come many at a time.
            delay(1_000)
            load()
        }
    }

    private suspend fun load() {
        show(readLibrary())
        // Reading the files takes a while the first time, so the music is shown before.
        if (cimaise.library.findYears(tracks.value.orEmpty())) show(readLibrary())
        planMeasuring()
    }

    val measuring: StateFlow<Measuring> get() = cimaise.loudness.state

    fun setSound(sound: SoundSettings) {
        settings.setSound(sound)
        viewModelScope.launch { planMeasuring() }
    }

    /** For when the phone charges. */
    private suspend fun planMeasuring() {
        val library = _library.value ?: return
        val sameVolume = settings.sound.value.sameVolume
        if (!sameVolume) cimaise.loudness.stop()
        val loudnessLeft = sameVolume && cimaise.loudness.count(library.allTracks)
        val soundsLeft = cimaise.soundPrints.count(cimaise.music(library))
        if (loudnessLeft || soundsLeft) MeasuringJob.plan(cimaise) else MeasuringJob.cancel(cimaise)
    }

    /** Starts at once, or stops. */
    fun toggleMeasuring() {
        if (measuring.value.isRunning) cimaise.loudness.stop() else cimaise.scope.launch { cimaise.measureLoudness() }
    }

    val hearing: StateFlow<Measuring> get() = cimaise.soundPrints.state

    fun toggleHearing() {
        if (hearing.value.isRunning) cimaise.soundPrints.stop() else cimaise.scope.launch { cimaise.listenToTracks() }
    }

    /** Plays [track], then those that sound close to it. */
    fun playMoreLike(track: Track) {
        viewModelScope.launch {
            val closest = cimaise.soundPrints.closest(track, cimaise.music(_library.value ?: return@launch))
            when {
                closest == null -> say(R.string.listen_first)
                closest.isEmpty() -> say(R.string.not_heard)
                else -> player.play(moreLike(track, closest))
            }
        }
    }

    private suspend fun readLibrary() =
        cimaise.library.load(settings.minSeconds.value * 1000L, settings.excludedFolders.value)

    private fun show(music: Music) {
        tracks.value = music.tracks
        _folders.value = music.folders
        _library.value = music.library
    }

    fun setFolderIncluded(folder: String, included: Boolean) {
        settings.setFolderIncluded(folder, included)
        refresh()
    }

    fun setMinSeconds(seconds: Int) {
        settings.setMinSeconds(seconds)
        refresh()
    }

    private val _messages = Channel<UiMessage>(Channel.BUFFERED)
    val messages: Flow<UiMessage> = _messages.receiveAsFlow()

    // In the scope of the app, so that leaving it halfway does not cut the file short.
    fun saveBackup(file: Uri) {
        cimaise.scope.launch {
            say(if (cimaise.backups.save(file)) R.string.backup_saved else R.string.backup_failed)
        }
    }

    val files = TrackFiles(app, cimaise.library)

    /** Of the track being played, read when the player opens. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val lyrics: StateFlow<TrackLyrics?> = player.state
        .map { it.current?.mediaId }
        .distinctUntilChanged()
        .mapLatest { id -> id?.let { TrackLyrics(it, it.toLongOrNull()?.let { number -> files.lyrics(number) }) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Kept here because Android's question covers the screen, which can be turned meanwhile. */
    val deleting = MutableStateFlow<TrackToDelete?>(null)

    /** For the versions of Android where the app deletes the file itself. */
    fun deleteFile() {
        val track = deleting.value?.track ?: return
        viewModelScope.launch { onDeleted(files.delete(track.id)) }
    }

    fun onDeleted(done: Boolean) {
        val track = deleting.value?.track ?: return refresh()
        deleting.value = null
        if (done) {
            player.removeAll(track.id)
            refresh()
        }
        viewModelScope.launch { say(if (done) R.string.deleted else R.string.delete_failed, track.title) }
    }

    /** The track whose details are shown. */
    val details = MutableStateFlow<TrackDetails?>(null)

    fun showDetails(track: Track) {
        viewModelScope.launch {
            val found = files.details(track)
            if (found == null) say(R.string.open_failed) else details.value = found
        }
    }

    private val _opened = Channel<Unit>(Channel.CONFLATED)

    /** Something was opened from another app and is now playing. */
    val opened: Flow<Unit> = _opened.receiveAsFlow()

    /** Plays a file given by another app: the track of the library when it is one. */
    fun open(file: Uri) {
        viewModelScope.launch {
            val known = files.idOf(file)?.let { cimaise.library.tracksById()[it] }
            val track = known ?: files.read(file, OpenedFiles.add(file))
            if (track == null) return@launch say(R.string.open_failed)
            if (known == null) OpenedFiles.keepReadable(cimaise, file)
            withTimeoutOrNull(OPEN_TIMEOUT_MS) { player.open(track) } ?: return@launch
            _opened.send(Unit)
        }
    }

    /** Plays what the assistant has been asked for. */
    fun play(request: VoiceRequest) {
        viewModelScope.launch {
            val choice = withContext(Dispatchers.Default) { cimaise.readCatalogue().find(request) }
                ?: return@launch say(R.string.nothing_found, request.words)
            player.state.first { it.connected }
            if (choice.shuffle) player.shuffle(choice.tracks) else player.play(choice.tracks, choice.start)
        }
    }

    /** Null when it is off. */
    val autoBackup: StateFlow<AutoBackupState?> get() = cimaise.autoBackup.state

    fun startAutoBackup(folder: Uri) {
        cimaise.scope.launch {
            say(if (cimaise.autoBackup.start(folder)) R.string.backup_saved else R.string.backup_failed)
        }
    }

    fun stopAutoBackup() {
        cimaise.scope.launch { cimaise.autoBackup.stop() }
    }

    fun restoreBackup(file: Uri) {
        cimaise.scope.launch {
            val restored = cimaise.backups.restore(file)
            say(if (restored) R.string.backup_restored else R.string.backup_unreadable)
            if (restored) viewModelScope.launch { refresh() }
        }
    }

    /** The favourite tracks, then the named playlists in alphabetical order. Null until they are read. */
    val playlists: StateFlow<List<PlaylistOnPhone>?> = combine(
        cimaise.playlists.follow(),
        tracks.filterNotNull().map(::TrackFinder),
    ) { playlists, finder ->
        playlists.map { PlaylistOnPhone.of(it, finder) }.sortedByName { it.name }.sortedByDescending { it.isFavourites }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Those that fill themselves from the library and the listening history. */
    val filledPlaylists: StateFlow<List<FilledPlaylist>> =
        combine(_library.filterNotNull(), cimaise.plays.trackListens(), ::autoPlaylists)
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Where the long recordings were left, by the number of the track. Read at once, as it adds a button to an album. */
    val positions: StateFlow<Map<Long, KeptPosition>> = cimaise.positions.follow()
        .map { all -> all.associateBy { it.track.id } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** By number. */
    val favourites: StateFlow<Set<Long>> = playlists
        .map { all -> all?.firstOrNull { it.isFavourites }?.tracks.orEmpty().mapTo(HashSet()) { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun toggleFavourite(track: PlayedTrack) {
        val known = playlists.value?.firstOrNull { it.isFavourites }?.entries.orEmpty().filter { it.track.id == track.id }
        edit { if (known.isEmpty()) addFavourites(listOf(track)) else known.forEach { deleteTrack(it.saved.id) } }
    }

    /** Plays the whole library in a random order, or as much of it as a playlist can hold and stay quick. */
    fun shuffleEverything() = shuffle(library.value?.albums?.flatMap { it.tracks }.orEmpty())

    fun shuffle(tracks: List<Track>) =
        player.shuffle(if (tracks.size > MAX_TRACKS) tracks.shuffled().take(MAX_TRACKS) else tracks)

    /** From a long list, only the tracks that follow the one chosen are kept. */
    fun play(tracks: List<Track>, start: Int) =
        if (tracks.size > MAX_TRACKS) player.play(tracks.drop(start).take(MAX_TRACKS)) else player.play(tracks, start)

    fun createPlaylist(name: String, tracks: List<PlayedTrack>) = edit {
        create(name, tracks)
        say(R.string.saved_in, name)
    }

    fun addToPlaylist(playlist: PlaylistOnPhone, tracks: List<PlayedTrack>) = edit {
        append(playlist.id, tracks)
        say(R.string.saved_in, playlist.name)
    }

    fun renamePlaylist(id: Long, name: String) = edit { rename(id, name) }

    fun deletePlaylist(playlist: PlaylistOnPhone) = edit { delete(playlist.id) }

    fun putBack(deleted: PlaylistOnPhone) = edit { putBack(deleted.saved) }

    fun moveInPlaylist(moved: PlaylistEntry, target: PlaylistEntry) =
        edit { move(moved.saved.playlistId, moved.saved.id, target.saved.id) }

    fun removeFromPlaylist(entry: PlaylistEntry) = edit { deleteTrack(entry.saved.id) }

    fun putBack(removed: PlaylistEntry) = edit { putBack(removed.saved) }

    fun importPlaylist(file: Uri) = edit {
        val imported = cimaise.playlistFiles.import(file)
        if (imported == null) say(R.string.import_failed) else say(R.string.imported, imported.found, imported.total)
    }

    fun exportPlaylist(file: Uri, name: String, playlist: PlaylistOnPhone) = edit {
        say(if (cimaise.playlistFiles.export(file, name, playlist.tracks)) R.string.exported else R.string.export_failed)
    }

    /** In the scope of the app, so that a change is kept even when the app is left at once. */
    private fun edit(change: suspend PlaylistDao.() -> Unit) {
        cimaise.scope.launch { cimaise.playlists.change() }
    }

    private suspend fun say(text: Int, vararg details: Any) = _messages.send(UiMessage(text, *details))

    override fun onCleared() = player.release()

    private fun thisWeek() = weekStart(LocalDate.now(), WeekFields.of(Locale.getDefault()).firstDayOfWeek)
}
