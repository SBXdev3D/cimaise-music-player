package io.github.sbxdev3d.cimaise.data

import androidx.annotation.StringRes
import io.github.sbxdev3d.cimaise.R

private const val DAY_S = 24L * 3600

/** The playlists that fill themselves. */
enum class AutoPlaylist(@param:StringRes val label: Int) {
    MostPlayed(R.string.most_played),
    RecentlyAdded(R.string.recently_added),
    NeverPlayed(R.string.never_played),
    ;

    /** Never the number of a playlist of the database. */
    val id: Long get() = -1L - ordinal

    /** [listens] holds the tracks that were played. */
    fun tracks(library: Library, listens: List<TrackListens>): List<Track> {
        val all = library.albums.flatMap { it.tracks }
        return when (this) {
            MostPlayed -> {
                val byId = all.associateBy { it.id }
                listens.sortedWith(compareByDescending<TrackListens> { it.listens }.thenByDescending { it.totalMs })
                    .mapNotNull { byId[it.trackId] }
                    .take(MAX_LENGTH)
            }
            // By day, or an album copied one file after the other would be backwards.
            RecentlyAdded -> all.sortedByDescending { it.addedAt / DAY_S }.take(MAX_LENGTH)
            NeverPlayed -> {
                val played = listens.mapTo(HashSet()) { it.trackId }
                all.filter { it.id !in played }
            }
        }
    }

    companion object {
        /** Of those that would otherwise hold everything. */
        const val MAX_LENGTH = 100
    }
}

/** One of them, as it is now. */
data class FilledPlaylist(val kind: AutoPlaylist, val tracks: List<Track>)

/** Without those that have nothing in them. */
fun autoPlaylists(library: Library, listens: List<TrackListens>): List<FilledPlaylist> =
    AutoPlaylist.entries.map { FilledPlaylist(it, it.tracks(library, listens)) }.filter { it.tracks.isNotEmpty() }
