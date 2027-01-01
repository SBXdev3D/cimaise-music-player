package io.github.sbxdev3d.cimaise

import android.app.Application
import io.github.sbxdev3d.cimaise.data.AutoBackup
import io.github.sbxdev3d.cimaise.data.BackupFiles
import io.github.sbxdev3d.cimaise.data.CimaiseDatabase
import io.github.sbxdev3d.cimaise.data.Library
import io.github.sbxdev3d.cimaise.data.Loudness
import io.github.sbxdev3d.cimaise.data.MusicLibrary
import io.github.sbxdev3d.cimaise.data.PlaylistFiles
import io.github.sbxdev3d.cimaise.data.PlaylistStore
import io.github.sbxdev3d.cimaise.data.Settings
import io.github.sbxdev3d.cimaise.data.SoundPrints
import io.github.sbxdev3d.cimaise.data.Track
import io.github.sbxdev3d.cimaise.data.nextLike
import io.github.sbxdev3d.cimaise.playback.Volume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Holds the few objects shared by the screens and the playback service. */
class CimaiseApp : Application() {

    /** Outlives the screens and the service, so a listen is still saved while they close. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings by lazy { Settings(this) }
    /** Used on the main thread only. */
    val volume by lazy { Volume(this, settings) }
    val playlistStore by lazy { PlaylistStore(this, scope) }
    val library by lazy { MusicLibrary(this) }
    val loudness by lazy { Loudness(this) }
    val soundPrints by lazy { SoundPrints(this) }
    private val database by lazy { CimaiseDatabase.create(this) }
    val plays by lazy { database.plays() }
    val playlists by lazy { database.playlists() }
    val positions by lazy { database.positions() }
    val playlistFiles by lazy { PlaylistFiles(this, playlists, library) }
    val backups by lazy { BackupFiles(this, settings, plays, playlists, positions, library) }
    val autoBackup by lazy { AutoBackup(this, backups) }

    /** For what runs without the screens. Null when the access to the music was taken back. */
    suspend fun readLibrary(): Library? = try {
        library.load(settings.minSeconds.value * 1000L, settings.excludedFolders.value).library
    } catch (_: SecurityException) {
        null
    }

    suspend fun measureLoudness() {
        loudness.measure(readLibrary()?.allTracks ?: return)
    }

    suspend fun listenToTracks() {
        soundPrints.measure(music(readLibrary() ?: return))
    }

    /** What to play after the tracks [heard], to stay close to one of them. Nothing when that is not known. */
    suspend fun nextLike(trackId: Long, heard: Set<Long>): List<Track> {
        val library = readLibrary() ?: return emptyList()
        val music = music(library)
        val track = music.firstOrNull { it.id == trackId } ?: return emptyList()
        val closest = soundPrints.closest(track, music) ?: return emptyList()
        return nextLike(track, closest, library.allTracks.filter { it.id in heard })
    }

    /** Nobody asks for more like an audiobook. */
    fun music(library: Library): List<Track> = library.allTracks.filter { !it.isSpoken }
}
