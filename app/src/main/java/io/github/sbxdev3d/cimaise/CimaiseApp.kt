package io.github.sbxdev3d.cimaise

import android.app.Application
import io.github.sbxdev3d.cimaise.data.BackupFiles
import io.github.sbxdev3d.cimaise.data.CimaiseDatabase
import io.github.sbxdev3d.cimaise.data.MusicLibrary
import io.github.sbxdev3d.cimaise.data.PlaylistStore
import io.github.sbxdev3d.cimaise.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Holds the few objects shared by the screens and the playback service. */
class CimaiseApp : Application() {

    /** Outlives the screens and the service, so a listen is still saved while they close. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings by lazy { Settings(this) }
    val playlistStore by lazy { PlaylistStore(this, scope) }
    val library by lazy { MusicLibrary(this) }
    val plays by lazy { CimaiseDatabase.create(this).plays() }
    val backups by lazy { BackupFiles(this, settings, plays, library) }
}
