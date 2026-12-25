package io.github.sbxdev3d.cimaise.data

/** More than two days of music. A longer playlist would be slow to send to the player. */
const val MAX_TRACKS = 1_000

/** What to play, from the track number [start]. */
data class Choice(val tracks: List<Track>, val start: Int = 0, val shuffle: Boolean = false)

data class PlaylistToHear(val id: Long, val name: String, val tracks: List<Track>)

/** What someone has asked the phone's assistant for. The names are only there when it has understood them. */
data class VoiceRequest(
    val words: String = "",
    val title: String? = null,
    val album: String? = null,
    val band: String? = null,
    val genre: String? = null,
    val playlist: String? = null,
) {
    /** "Play some music" */
    val isForAnything: Boolean get() = listOf(words, title, album, band, genre, playlist).all { it.isNullOrBlank() }
}

/** What can be chosen from outside the app's own screens: in a car, or by voice. */
class Catalogue(val library: Library, val playlists: List<PlaylistToHear>) {

    private val index by lazy { SearchIndex(library) }
    private val genres by lazy { Browse(library).genres }

    /** [id] is one of the names made by [Ids]. Null when it stands for nothing that can be played, or not any more. */
    fun choose(id: String): Choice? {
        val shuffle = id.startsWith(Ids.SHUFFLE)
        val (kind, name) = id.removePrefix(Ids.SHUFFLE).split('/', limit = 2).takeIf { it.size == 2 } ?: return null
        val number = name.substringBefore('/').toLongOrNull()
        val inside = name.substringAfter('/', "")
        return when (kind) {
            Ids.ALL -> Choice(library.albums.flatMap { it.tracks })
            Ids.ALBUM -> library.album(number ?: return null)?.tracks?.let { tracks ->
                Choice(tracks, tracks.indexOfFirst { it.id == inside.toLongOrNull() }.coerceAtLeast(0))
            }
            Ids.BAND -> library.band(name)?.let { Choice(it.allTracks()) }
            Ids.PLAYLIST -> playlists.firstOrNull { it.id == number }?.let { playlist ->
                // The same track can be there twice, so its place counts, unless the playlist was changed since.
                val place = inside.substringBefore('/').toIntOrNull() ?: 0
                val track = inside.substringAfter('/', "").toLongOrNull()
                val isThere = track == null || playlist.tracks.getOrNull(place)?.id == track
                Choice(playlist.tracks, if (isThere) place else playlist.tracks.indexOfFirst { it.id == track }.coerceAtLeast(0))
            }
            else -> null
        }?.copy(shuffle = shuffle)?.limited()
    }

    /** Null when nothing fits. */
    fun find(request: VoiceRequest): Choice? {
        fun String?.known() = this?.takeUnless { it.isBlank() }
        val band = request.band.known()
        val named = when {
            request.isForAnything -> return Choice(library.albums.flatMap { it.tracks }, shuffle = true).limited()
            request.playlist.known() != null -> playlist(request.playlist.orEmpty())
            request.title.known() != null -> search("${request.title} ${band.orEmpty()}").tracks.firstOrNull()?.let(::track)
            request.album.known() != null -> search("${request.album} ${band.orEmpty()}").albums.firstOrNull()?.let(::album)
            band != null -> search(band).bands.firstOrNull()?.let(::band)
            request.genre.known() != null -> genre(request.genre.orEmpty())
            else -> null
        }
        return (named ?: byWords(request.words))?.limited()
    }

    fun search(words: String): SearchResults {
        val found = index.search(words)
        if (!found.isEmpty) return found
        // "Halo by Beyoncé": the words that are in no name are left out.
        val known = words.split(' ').filterNot { index.search(it).isEmpty }
        return if (known.isEmpty()) found else index.search(known.joinToString(" "))
    }

    private fun byWords(words: String): Choice? {
        val text = words.forSearch()
        if (text.isEmpty()) return null
        val found = search(words)
        fun String.isIt() = forSearch() == text
        // The whole name first, then the nearest.
        return playlist(words)
            ?: found.bands.firstOrNull { it.name.isIt() }?.let(::band)
            ?: found.albums.firstOrNull { it.title.isIt() }?.let(::album)
            ?: found.tracks.firstOrNull { it.title.isIt() }?.let(::track)
            ?: genre(words)
            ?: found.bands.firstOrNull()?.let(::band)
            ?: found.albums.firstOrNull()?.let(::album)
            ?: found.tracks.firstOrNull()?.let(::track)
    }

    private fun playlist(name: String) = playlists
        .firstOrNull { it.tracks.isNotEmpty() && it.name.forSearch() == name.forSearch() }?.let { Choice(it.tracks) }

    private fun genre(name: String) =
        genres.firstOrNull { it.name.forSearch() == name.forSearch() }?.let { Choice(it.tracks, shuffle = true) }

    private fun band(band: Band) = Choice(band.allTracks(), shuffle = true)

    private fun album(album: Album) = Choice(album.tracks)

    /** The rest of its album follows. */
    private fun track(track: Track): Choice {
        val tracks = library.album(track.albumId)?.tracks ?: listOf(track)
        return Choice(tracks, tracks.indexOfFirst { it.id == track.id }.coerceAtLeast(0))
    }

    private fun Band.allTracks() = albums.flatMap { it.tracks }

    private fun Choice.limited(): Choice? = when {
        tracks.isEmpty() -> null
        tracks.size <= MAX_TRACKS -> this
        shuffle -> copy(tracks = tracks.shuffled().take(MAX_TRACKS), start = 0)
        else -> copy(tracks = tracks.drop(start).take(MAX_TRACKS), start = 0)
    }

    /** The names under which other apps see what is in the library. */
    object Ids {
        const val ROOT = "root"
        const val ALBUMS = "albums"
        const val BANDS = "bands"
        const val PLAYLISTS = "playlists"
        const val SHUFFLE = "shuffle/"

        internal const val ALL = "all"
        internal const val ALBUM = "album"
        internal const val BAND = "band"
        internal const val PLAYLIST = "playlist"

        const val EVERYTHING = "$SHUFFLE$ALL/"

        fun album(id: Long) = "$ALBUM/$id"
        fun track(track: Track) = "$ALBUM/${track.albumId}/${track.id}"
        fun band(name: String) = "$BAND/$name"
        fun playlist(id: Long) = "$PLAYLIST/$id"
        fun track(playlist: Long, place: Int, track: Track) = "$PLAYLIST/$playlist/$place/${track.id}"
    }
}
