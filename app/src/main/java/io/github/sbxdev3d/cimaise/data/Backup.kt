package io.github.sbxdev3d.cimaise.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A named playlist, away from the database. */
data class PlaylistCopy(val name: String, val tracks: List<PlayedTrack>, val isFavourites: Boolean = false)

/** The listening history, the named playlists and the settings, as text that can be kept anywhere. */
data class Backup(
    val settings: SettingsCopy,
    val plays: List<Play>,
    /** The tracks of [plays] that were still on the phone. */
    val tracks: List<PlayedTrack>,
    val playlists: List<PlaylistCopy> = emptyList(),
    /** Where long recordings were left. */
    val positions: List<KeptPosition> = emptyList(),
) {
    /**
     * The plays with the numbers that this phone gives to the same tracks. The time spent on tracks that
     * are not here still counts, but never for another track that happens to have the same number.
     */
    fun playsFor(library: Collection<Track>): List<Play> {
        val finder = TrackFinder(library)
        val samePhone = finder.isSamePhone(tracks)
        val here = tracks.associate { it.id to finder.find(it) }
        return plays.map { play ->
            val track = here[play.trackId]
            when {
                track != null -> play.copy(trackId = track.id, albumId = track.albumId)
                samePhone -> play
                else -> play.copy(trackId = 0, albumId = 0)
            }
        }
    }

    fun encode(): String = JSONObject()
        .put("app", APP)
        .put("version", VERSION)
        .put(
            "settings",
            JSONObject()
                .put("theme", settings.theme.name)
                .put("coverSize", settings.coverSize.name)
                .put("minSeconds", settings.minSeconds)
                .put("excludedFolders", JSONArray(settings.excludedFolders.toList()))
                .put("sameVolume", settings.sound.sameVolume)
                .put("crossfadeSeconds", settings.sound.crossfadeSeconds)
                .put("equaliser", JSONArray(settings.sound.equaliser))
                .put("volumeCuts", settings.volume.cuts)
                .put("volumeInBackground", settings.volume.inBackground)
                .put("exhibitionWall", settings.exhibition.wall)
                .put("exhibitionClock", settings.exhibition.clock)
                .put("keepMood", settings.keepMood),
        )
        .put(
            "tracks",
            tracks.toJson(),
        )
        .put(
            "playlists",
            JSONArray(
                playlists.map {
                    JSONObject()
                        .put("name", it.name)
                        .put("favourites", it.isFavourites)
                        .put("tracks", it.tracks.toJson())
                },
            ),
        )
        .put(
            "positions",
            JSONArray(
                positions.map {
                    it.track.toJson().put("positionMs", it.positionMs).put("savedAt", it.savedAt)
                },
            ),
        )
        .put(
            "plays",
            JSONArray(
                plays.map {
                    JSONObject()
                        .put("track", it.trackId)
                        .put("album", it.albumId)
                        .put("band", it.band)
                        .put("startedAt", it.startedAt)
                        .put("listenedMs", it.listenedMs)
                },
            ),
        )
        .toString()

    companion object {
        private const val APP = "cimaise"

        /** 2 added the playlists, 3 the favourite tracks, and 4 the positions. */
        private const val VERSION = 4
        private const val DAY_MS = 86_400_000L

        /** Null when the text is something else, is damaged, or comes from a later version that saves more. */
        fun decode(text: String): Backup? = try {
            val root = JSONObject(text)
            if (root.optString("app") != APP || root.getInt("version") !in 1..VERSION) {
                null
            } else {
                val settings = root.getJSONObject("settings")
                Backup(
                    settings = SettingsCopy(
                        theme = named(settings.optString("theme"), ThemeChoice.System),
                        coverSize = named(settings.optString("coverSize"), CoverSize.Medium),
                        minSeconds = settings.optInt("minSeconds", 30).coerceIn(0, 60),
                        excludedFolders = settings.getJSONArray("excludedFolders")
                            .let { folders -> List(folders.length(), folders::getString) }
                            .toSet(),
                        // Not there before version 0.12.0.
                        sound = SoundSettings(
                            settings.optBoolean("sameVolume"),
                            settings.optInt("crossfadeSeconds"),
                            settings.optJSONArray("equaliser")?.let { all -> List(all.length()) { all.optInt(it) } }.orEmpty(),
                        ).checked(),
                        // Not there before version 0.19.0.
                        volume = VolumeSettings(
                            settings.optInt("volumeCuts", 4),
                            settings.optBoolean("volumeInBackground"),
                        ).checked(),
                        // Not there before version 0.20.0.
                        exhibition = ExhibitionSettings(
                            settings.optBoolean("exhibitionWall", true),
                            settings.optBoolean("exhibitionClock", true),
                        ),
                        // Not there before version 0.21.0.
                        keepMood = settings.optBoolean("keepMood"),
                    ),
                    plays = root.getJSONArray("plays").objects().map {
                        Play(
                            trackId = it.getLong("track"),
                            albumId = it.getLong("album"),
                            band = it.getString("band"),
                            startedAt = it.getLong("startedAt"),
                            listenedMs = it.getLong("listenedMs"),
                        )
                    }.filter { it.startedAt > 0 && it.listenedMs in 1..DAY_MS },
                    tracks = root.getJSONArray("tracks").tracks(),
                    playlists = root.optJSONArray("playlists")?.objects().orEmpty().map {
                        PlaylistCopy(
                            it.getString("name"),
                            it.getJSONArray("tracks").tracks(),
                            it.optBoolean("favourites"),
                        )
                    },
                    positions = root.optJSONArray("positions")?.objects().orEmpty()
                        .map { KeptPosition(it.track(), it.getLong("positionMs"), it.getLong("savedAt")) }
                        .filter { it.positionMs >= 0 },
                )
            }
        } catch (_: JSONException) {
            null
        }

        private fun List<PlayedTrack>.toJson() = JSONArray(map { it.toJson() })

        private fun PlayedTrack.toJson() = JSONObject()
            .put("id", id)
            .put("title", title)
            .put("artist", artist)
            .put("album", album)
            .put("durationMs", durationMs)

        private fun JSONArray.tracks(): List<PlayedTrack> = objects().map { it.track() }

        private fun JSONObject.track() = PlayedTrack(
            id = getLong("id"),
            title = getString("title"),
            artist = getString("artist"),
            album = getString("album"),
            durationMs = getLong("durationMs"),
        )

        private fun JSONArray.objects(): List<JSONObject> = List(length(), ::getJSONObject)

        private inline fun <reified T : Enum<T>> named(name: String, default: T): T =
            enumValues<T>().firstOrNull { it.name == name } ?: default
    }
}

/**
 * What to save so that [present] also holds [restored]. Listens that are already there are left alone, so
 * restoring twice changes nothing, unless their track was missing then and has been copied to the phone since.
 */
fun changesToRestore(restored: List<Play>, present: List<Play>): List<Play> {
    val known = present.associateByTo(HashMap()) { it.startedAt }
    return restored.mapNotNull { play ->
        val old = known[play.startedAt]
        when {
            old == null -> play.also { known[play.startedAt] = it }
            old.trackId == 0L && play.trackId != 0L -> old.copy(trackId = play.trackId, albumId = play.albumId)
            else -> null
        }
    }
}

/** Those not in [present] under the same name with the same tracks. One that was changed since comes back beside it. */
fun playlistsToRestore(restored: List<PlaylistCopy>, present: List<PlaylistCopy>): List<PlaylistCopy> {
    val known = present.mapTo(HashSet()) { it.contents }
    return restored.filter { known.add(it.contents) }
}

private val PlaylistCopy.contents get() = name to tracks.map { it.names }

/** Writes backups to files chosen by the user, and reads them back. */
class BackupFiles(
    private val context: Context,
    private val settings: Settings,
    private val plays: PlayDao,
    private val playlists: PlaylistDao,
    private val positions: PositionDao,
    private val library: MusicLibrary,
) {
    /** False when the file could not be written. */
    suspend fun save(file: Uri): Boolean = withContext(Dispatchers.IO) {
        val history = plays.all()
        val played = history.mapTo(HashSet()) { it.trackId }
        val tracks = library.tracksById().values.filter { it.id in played }.map(::PlayedTrack)
        context.writeFile(file, Backup(settings.copy(), history, tracks, copies(), positions.all()).encode())
    }

    /** Adds to the history and the playlists without removing anything from them. False when the file is not a backup. */
    suspend fun restore(file: Uri): Boolean = withContext(Dispatchers.IO) {
        val text = context.readFile(file, MAX_BYTES)?.decodeToString()
        val backup = text?.let(Backup::decode) ?: return@withContext false
        val tracks = library.tracksById().values
        plays.save(changesToRestore(backup.playsFor(tracks), plays.all()))
        positions.save(positionsToRestore(backup.positions, positions.all(), tracks))
        val (favourites, named) = backup.playlists.partition { it.isFavourites }
        favourites.forEach { playlists.addFavourites(it.tracks) }
        playlistsToRestore(named, copies()).forEach { playlists.create(it.name, it.tracks) }
        settings.restore(backup.settings)
        true
    }

    private suspend fun copies() = playlists.all().map { list ->
        PlaylistCopy(list.playlist.name, list.tracks.map { it.track }, list.playlist.isFavourites)
    }

    private companion object {
        /** About 300,000 listens. */
        const val MAX_BYTES = 32 * 1024 * 1024
    }
}
