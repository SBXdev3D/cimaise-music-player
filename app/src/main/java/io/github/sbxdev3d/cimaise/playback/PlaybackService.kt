package io.github.sbxdev3d.cimaise.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.sbxdev3d.cimaise.CimaiseApp
import io.github.sbxdev3d.cimaise.MainActivity

/** Plays music in the background and connects it to the notification, lock screen and headphones. */
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null
    private var recorder: PlayRecorder? = null

    override fun onCreate() {
        super.onCreate()
        val app = application as CimaiseApp
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        recorder = PlayRecorder(player, app.plays, app.scope).also(player::addListener)

        session = MediaSession.Builder(this, player)
            .setCallback(SessionCallback)
            .setSessionActivity(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        recorder?.flush()
        recorder = null
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    private object SessionCallback : MediaSession.Callback {
        /**
         * Items arrive without their file address. It is rebuilt here from the track id, so another
         * app connected to this session can only ask for music from the phone's library.
         */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(
            mediaItems.mapNotNull { item ->
                item.mediaId.toLongOrNull()?.let { item.buildUpon().setUri(trackUri(it)).build() }
            },
        )
    }
}
