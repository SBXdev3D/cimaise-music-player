package io.github.sbxdev3d.cimaise.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** A playlist kept under a name. What is being played is a [SavedPlaylist], and has none. */
@Entity(tableName = "playlists")
data class NamedPlaylist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Empty for the favourite tracks, which are named in the language of the phone. */
    val name: String,
    /** The one filled with the heart. There is one at most. */
    @ColumnInfo(defaultValue = "0") val isFavourites: Boolean = false,
)

@Entity(
    tableName = "playlist_tracks",
    foreignKeys = [
        ForeignKey(NamedPlaylist::class, ["id"], ["playlistId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("playlistId")],
)
data class PlaylistTrack(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    /** Tracks are in this order. Numbers can be missing in between. */
    val position: Int,
    @Embedded(prefix = "track_") val track: PlayedTrack,
)

data class PlaylistWithTracks(
    @Embedded val playlist: NamedPlaylist,
    @Relation(parentColumn = "id", entityColumn = "playlistId") val unordered: List<PlaylistTrack>,
) {
    val tracks: List<PlaylistTrack> get() = unordered.sortedBy { it.position }
}

@Dao
interface PlaylistDao {
    @Transaction
    @Query("SELECT * FROM playlists")
    fun follow(): Flow<List<PlaylistWithTracks>>

    @Transaction
    @Query("SELECT * FROM playlists")
    suspend fun all(): List<PlaylistWithTracks>

    @Insert
    suspend fun insert(playlist: NamedPlaylist): Long

    @Insert
    suspend fun insert(tracks: List<PlaylistTrack>)

    @Update
    suspend fun update(tracks: List<PlaylistTrack>)

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM playlist_tracks WHERE id = :id")
    suspend fun deleteTrack(id: Long)

    @Query("SELECT COUNT(*) FROM playlists WHERE id = :id")
    suspend fun count(id: Long): Int

    @Query("SELECT * FROM playlist_tracks WHERE playlistId = :id ORDER BY position")
    suspend fun tracks(id: Long): List<PlaylistTrack>

    @Transaction
    suspend fun create(name: String, tracks: List<PlayedTrack>) {
        append(insert(NamedPlaylist(name = name)), tracks)
    }

    @Transaction
    suspend fun append(id: Long, tracks: List<PlayedTrack>) {
        // It can have been deleted in the meantime.
        if (count(id) == 0) return
        val next = (tracks(id).lastOrNull()?.position ?: -1) + 1
        insert(tracks.mapIndexed { i, track -> PlaylistTrack(playlistId = id, position = next + i, track = track) })
    }

    @Query("SELECT id FROM playlists WHERE isFavourites LIMIT 1")
    suspend fun favouritesId(): Long?

    /** Adds those that are not there yet. */
    @Transaction
    suspend fun addFavourites(tracks: List<PlayedTrack>) {
        val id = favouritesId() ?: insert(NamedPlaylist(name = "", isFavourites = true))
        val known = tracks(id).mapTo(HashSet()) { it.track.names }
        append(id, tracks.filter { known.add(it.names) })
    }

    /** Puts back a deleted playlist as it was. */
    @Transaction
    suspend fun putBack(deleted: PlaylistWithTracks) {
        insert(deleted.playlist)
        insert(deleted.unordered)
    }

    /** Puts back a removed track, unless its playlist was deleted since. */
    @Transaction
    suspend fun putBack(removed: PlaylistTrack) {
        if (count(removed.playlistId) > 0) insert(listOf(removed))
    }

    /** Gives the track [movedId] the place of [targetId]. */
    @Transaction
    suspend fun move(id: Long, movedId: Long, targetId: Long) {
        update(tracks(id).withMoved(movedId, targetId))
    }
}

/** The tracks that change place when [movedId] takes the one of [targetId]. */
internal fun List<PlaylistTrack>.withMoved(movedId: Long, targetId: Long): List<PlaylistTrack> {
    val from = indexOfFirst { it.id == movedId }
    val to = indexOfFirst { it.id == targetId }
    if (from < 0 || to < 0) return emptyList()
    val order = toMutableList().apply { add(to, removeAt(from)) }
    return order.mapIndexedNotNull { place, track ->
        val position = this[place].position
        if (track.position == position) null else track.copy(position = position)
    }
}

/** A track of a playlist, as it is on this phone. */
data class PlaylistEntry(val saved: PlaylistTrack, val track: Track)

/** A named playlist with the tracks that are on this phone. The others stay in it, and count in [missing]. */
data class PlaylistOnPhone(val saved: PlaylistWithTracks, val entries: List<PlaylistEntry>, val missing: Int) {
    val id: Long get() = saved.playlist.id
    val name: String get() = saved.playlist.name
    val isFavourites: Boolean get() = saved.playlist.isFavourites
    val tracks: List<Track> get() = entries.map { it.track }

    companion object {
        fun of(playlist: PlaylistWithTracks, finder: TrackFinder): PlaylistOnPhone {
            val all = playlist.tracks
            val here = all.mapNotNull { saved -> finder.find(saved.track)?.let { PlaylistEntry(saved, it) } }
            return PlaylistOnPhone(playlist, here, missing = all.size - here.size)
        }
    }
}

/** How many tracks of an imported file were on the phone. */
data class Imported(val name: String, val found: Int, val total: Int)

/** Reads and writes playlists as M3U files, which most music apps know. */
class PlaylistFiles(
    private val context: Context,
    private val playlists: PlaylistDao,
    private val library: MusicLibrary,
) {
    suspend fun export(file: Uri, name: String, tracks: List<Track>): Boolean = withContext(Dispatchers.IO) {
        context.writeFile(file, encodeM3u(name, tracks, library.paths()))
    }

    /** Null when no track of the file is on the phone. */
    suspend fun import(file: Uri): Imported? = withContext(Dispatchers.IO) {
        val content = context.readFile(file, MAX_BYTES)?.let(::decodeM3u) ?: return@withContext null
        val finder = FileFinder(library.tracksById().values, library.paths())
        val found = content.entries.mapNotNull(finder::find)
        if (found.isEmpty()) return@withContext null
        val name = content.name ?: nameOf(file)
        playlists.create(name, found.map(::PlayedTrack))
        Imported(name, found.size, content.entries.size)
    }

    private fun nameOf(file: Uri): String = opening {
        context.contentResolver.query(file, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "M3U"

    private companion object {
        const val MAX_BYTES = 8 * 1024 * 1024
    }
}
