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
                .put("equaliser", JSONArray(settings.sound.equaliser)),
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
        
        /** 2 added the playlists, and 3 the favourite tracks. */
        private const val VERSION = 3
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
                )
            }
        } catch (_: JSONException) {
            null
        }

        private fun List<PlayedTrack>.toJson() = JSONArray(
            map {
                JSONObject()
                    .put("id", it.id)
                    .put("title", it.title)
                    .put("artist", it.artist)
                    .put("album", it.album)
                    .put("durationMs", it.durationMs)
            },
        )

        private fun JSONArray.tracks(): List<PlayedTrack> = objects().map {
            PlayedTrack(
                id = it.getLong("id"),
                title = it.getString("title"),
                artist = it.getString("artist"),
                album = it.getString("album"),
                durationMs = it.getLong("durationMs"),
            )
        }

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
    private val library: MusicLibrary,
) {
    /** False when the file could not be written. */
    suspend fun save(file: Uri): Boolean = withContext(Dispatchers.IO) {
        val history = plays.all()
        val played = history.mapTo(HashSet()) { it.trackId }
        val tracks = library.tracksById().values.filter { it.id in played }.map(::PlayedTrack)
        context.writeFile(file, Backup(settings.copy(), history, tracks, copies()).encode())
    }

    /** Adds to the history and the playlists without removing anything from them. False when the file is not a backup. */
    suspend fun restore(file: Uri): Boolean = withContext(Dispatchers.IO) {
        val text = context.readFile(file, MAX_BYTES)?.decodeToString()
        val backup = text?.let(Backup::decode) ?: return@withContext false
        plays.save(changesToRestore(backup.playsFor(library.tracksById().values), plays.all()))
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
