package io.github.sbxdev3d.cimaise.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import io.github.sbxdev3d.cimaise.CimaiseApp
import io.github.sbxdev3d.cimaise.MainActivity
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.SavedPlaylist
import io.github.sbxdev3d.cimaise.playback.PlayerWidget.Companion.isOn
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Plays music in the background and connects it to the notification, lock screen and headphones. */
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null
    private var recorder: PlayRecorder? = null
    private lateinit var playlist: Playlist
    private lateinit var sleep: SleepTimer
    private lateinit var restoring: Job
    private val scope = MainScope()
    private var showing: Job? = null

    @androidx.annotation.OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val app = application as CimaiseApp
        // Some formats, such as raw AAC, have no index. Without this they could not be seeked.
        val extractors = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
        val sound = SoundProcessor().apply { settings = app.settings.sound.value }
        val player = ExoPlayer.Builder(this, SoundRenderers(this, sound), DefaultMediaSourceFactory(this, extractors))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setLoadControl(loadControl())
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        recorder = PlayRecorder(player, app.plays, app.scope) { app.autoBackup.saveIfDue() }.also(player::addListener)
        playlist = Playlist(player, app.playlistStore, scope).also(player::addListener)
        sleep = SleepTimer(player, scope) {
            sound.canMix = it != Sleep.AtEndOfTrack
            session?.sessionExtras = it.toBundle()
        }.also(player::addListener)
        player.setPlaybackSpeed(app.settings.speed)
        scope.launch {
            app.settings.sound.collect { new ->
                val old = sound.settings
                sound.settings = new
                // The equaliser is heard at once. The rest is already part of the seconds kept for the crossfade.
                if (old.copy(equaliser = new.equaliser) != new) player.hearChangeNow()
            }
        }
        player.addListener(
            object : Player.Listener {
                override fun onPlaybackParametersChanged(parameters: PlaybackParameters) {
                    app.settings.speed = parameters.speed
                    if (sound.settings.crossfadeSeconds > 0) player.hearChangeNow()
                }

                override fun onEvents(player: Player, events: Player.Events) {
                    if (events.containsAny(
                            Player.EVENT_MEDIA_ITEM_TRANSITION,
                            Player.EVENT_PLAY_WHEN_READY_CHANGED,
                            Player.EVENT_PLAYBACK_STATE_CHANGED,
                        )
                    ) {
                        showInWidget(player.currentMediaItem, player.isOn)
                    }
                }
            },
        )
        restoring = scope.launch {
            val found = loadLast(app)
            // Something may have been played in the meantime.
            if (found != null && player.mediaItemCount == 0) playlist.restore(found.first, found.second)
            playlist.saving = true
            if (player.mediaItemCount > 0) playlist.save()
        }

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider(this).apply { setSmallIcon(R.drawable.ic_notification) },
        )

        session = MediaSession.Builder(this, player)
            .setCallback(SessionCallback())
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

    /** Prepares again the sound that waits to be heard. */
    private fun Player.hearChangeNow() {
        if (playbackState == Player.STATE_READY) seekTo(currentPosition)
    }

    /** Outlives the service, so that the widget does not keep saying that the music plays. */
    private fun showInWidget(item: MediaItem?, isOn: Boolean) {
        showing?.cancel()
        showing = (application as CimaiseApp).scope.launch { PlayerWidget.show(applicationContext, item, isOn) }
    }

    override fun onDestroy() {
        // Without a restored playlist there is nothing new to show.
        session?.player?.currentMediaItem?.let { showInWidget(it, isOn = false) }
        playlist.save()
        scope.cancel()
        recorder?.flush()
        recorder = null
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    /** The last playlist, without the tracks that have left the phone. Null when nothing is left of it. */
    private suspend fun loadLast(app: CimaiseApp): Pair<SavedPlaylist, List<MediaItem>>? {
        val saved = app.playlistStore.load() ?: return null
        val tracks = app.library.tracksById()
        val kept = saved.keeping(tracks::containsKey)
        if (kept.trackIds.isEmpty()) return null
        return kept to kept.trackIds.mapNotNull { tracks.getValue(it).toMediaItem().withAddress() }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private inner class SessionCallback : MediaSession.Callback {
        /** Other apps get the usual controls. Editing the playlist by position is for Cimaise's own screens. */
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val result = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
            if (controller.packageName == packageName) {
                result.setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                        .add(PlaylistCommands.Move)
                        .add(PlaylistCommands.Insert)
                        .add(PlaylistCommands.Open)
                        .add(PlaylistCommands.SetSleep)
                        .build(),
                )
            }
            return result.build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand == PlaylistCommands.Open) {
                scope.launch {
                    // Or the last playlist would be lost when the app has just started.
                    restoring.join()
                    PlaylistCommands.run(customCommand, args, playlist, sleep)
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            val done = PlaylistCommands.run(customCommand, args, playlist, sleep)
            return Futures.immediateFuture(
                SessionResult(if (done) SessionResult.RESULT_SUCCESS else SessionError.ERROR_NOT_SUPPORTED),
            )
        }

        /**
         * Items arrive without their file address. It is rebuilt here from the track id, so another
         * app connected to this session can only ask for music from the phone's library.
         */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(mediaItems.mapNotNull { it.withAddress() })

        /** Called when Play is pressed, on headphones for example, before the last playlist is back. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val answer = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            scope.launch {
                // Brings back shuffle and repeat, which the answer below does not hold.
                restoring.join()
                // Read again: the playlist may have been changed or cleared since the service started.
                val (saved, items) = loadLast(application as CimaiseApp) ?: run {
                    answer.setException(IllegalStateException("No playlist to resume"))
                    return@launch
                }
                if (isForPlayback) playlist.insistOnPlaying()
                answer.set(
                    MediaSession.MediaItemsWithStartPosition(items, saved.current.index, saved.current.positionMs),
                )
                // The session has just set the items again, which draws a new random order.
                if (isForPlayback) playlist.restoreOrder(saved)
            }
            return answer
        }
    }
}
