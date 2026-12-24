package io.github.sbxdev3d.cimaise.playback

import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import io.github.sbxdev3d.cimaise.CimaiseApp

/** Starts the music again from a headphone button when the app is closed, even after the phone restarts. */
@OptIn(UnstableApi::class)
class ResumeReceiver : MediaButtonReceiver() {
    /** Android stops an app that is started this way and then plays nothing. */
    override fun shouldStartForegroundService(context: Context, intent: Intent): Boolean {
        val app = context.applicationContext as CimaiseApp
        val saved = app.playlistStore.read() ?: return false
        return app.library.trackIds().let { onPhone -> saved.trackIds.any(onPhone::contains) }
    }
}
