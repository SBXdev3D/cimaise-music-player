package io.github.sbxdev3d.cimaise.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.sbxdev3d.cimaise.CimaiseApp
import io.github.sbxdev3d.cimaise.MainActivity
import io.github.sbxdev3d.cimaise.R
import kotlin.random.Random

/** Plays music in the background and connects it to the notification, lock screen and headphones. */
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null
    private var recorder: PlayRecorder? = null

    @androidx.annotation.OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val app = application as CimaiseApp
        // Some formats, such as raw AAC, have no index. Without this they could not be seeked.
        val extractors = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
        val player = ExoPlayer.Builder(this, DefaultMediaSourceFactory(this, extractors))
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
        player.addListener(ShuffleFromCurrent(player))

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider(this).apply { setSmallIcon(R.drawable.ic_notification) },
        )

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

    /** Left alone, the player could place the current track last and stop without playing the others. */
    @androidx.annotation.OptIn(UnstableApi::class)
    private class ShuffleFromCurrent(private val player: ExoPlayer) : Player.Listener {
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (!shuffleModeEnabled || player.mediaItemCount == 0) return
            val order = shuffledFrom(player.currentMediaItemIndex, player.mediaItemCount)
            player.setShuffleOrder(DefaultShuffleOrder(order, Random.nextLong()))
        }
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
