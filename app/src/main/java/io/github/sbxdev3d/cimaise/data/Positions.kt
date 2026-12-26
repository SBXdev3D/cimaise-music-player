package io.github.sbxdev3d.cimaise.data

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.util.Locale

/** Half an hour. Longer than nearly every piece of music, shorter than most mixes, concerts and programmes. */
private const val LONG_MS = 30L * 60_000

/** Nobody wants to hear the last seconds again. */
private const val END_MS = 10_000L

/** So little has been heard that it is the same as the start. */
private const val START_MS = 3_000L

/** The usual names, without spaces, in the languages of the app that write them in the files. */
private val SPOKEN_GENRES = setOf(
    "audiobook", "audiobooks", "podcast", "podcasts", "speech", "spokenword", "audiotheatre", "audiodrama", "hörbuch",
    "hörbücher", "hörspiel", "livreaudio", "livresaudio", "audiolibro", "audiolibros", "audiolibri", "audiolivro",
    "luisterboek", "audiobuch", "аудиокнига", "аудиокниги", "有声书", "有聲書", "オーディオブック", "오디오북",
)

private val separators = Regex("[\\s-]")

internal fun isSpoken(genre: String): Boolean = genre.lowercase(Locale.ROOT).replace(separators, "") in SPOKEN_GENRES

/** For audiobooks, podcasts and long recordings, listening goes on from where it stopped. */
val Track.keepsPlace: Boolean get() = isSpoken || durationMs >= LONG_MS || genres.any(::isSpoken)

/** Where the listening of a track stopped. */
@Entity(tableName = "positions", primaryKeys = ["track_id"])
data class KeptPosition(
    @Embedded(prefix = "track_") val track: PlayedTrack,
    val positionMs: Long,
    val savedAt: Long,
) {
    /** Where to go on: the start for a recording that was only begun, or heard to the end. */
    val resumeMs: Long get() = if (positionMs < START_MS || isHeard) 0 else positionMs

    /** To the end, or nearly. */
    val isHeard: Boolean get() = positionMs > track.durationMs - END_MS
}

@Dao
interface PositionDao {
    @Query("SELECT * FROM positions")
    fun follow(): Flow<List<KeptPosition>>

    @Query("SELECT * FROM positions")
    suspend fun all(): List<KeptPosition>

    @Upsert
    suspend fun save(positions: List<KeptPosition>)

    @Query("DELETE FROM positions WHERE track_id = :trackId")
    suspend fun forget(trackId: Long)
}

/** Android can have given the number of a track to another one since. */
fun Map<Long, KeptPosition>.of(track: PlayedTrack): KeptPosition? = this[track.id]?.takeIf { it.track.isStill(track) }

/** The place in [tracks] to go on from, such as the chapter of a book. Null when there is none. */
fun placeToGoOn(tracks: List<Track>, positions: Map<Long, KeptPosition>): Int? {
    val (place, last) = tracks.withIndex()
        .mapNotNull { (place, track) -> positions.of(PlayedTrack(track))?.takeIf { track.keepsPlace }?.let { place to it } }
        .maxByOrNull { (_, position) -> position.savedAt } ?: return null
    return (if (last.isHeard) place + 1 else place).takeIf { it in tracks.indices }
}

/** The positions of a backup for the tracks that are on this phone, unless they were listened to later here. */
fun positionsToRestore(restored: List<KeptPosition>, present: List<KeptPosition>, library: Collection<Track>): List<KeptPosition> {
    val finder = TrackFinder(library)
    val here = present.associateBy { it.track.id }
    return restored.mapNotNull { old ->
        val track = PlayedTrack(finder.find(old.track) ?: return@mapNotNull null)
        old.copy(track = track).takeIf { it.savedAt > (here.of(track)?.savedAt ?: 0) }
    }
}
