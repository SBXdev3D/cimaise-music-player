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
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import io.github.sbxdev3d.cimaise.CimaiseApp
import io.github.sbxdev3d.cimaise.MainActivity
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.SavedPlaylist
import io.github.sbxdev3d.cimaise.playback.PlayerWidget.Companion.isOn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SEEK_BACK_MS = 15_000L
private const val SEEK_FORWARD_MS = 30_000L

/** Plays music in the background and connects it to the notification, lock screen and headphones. */
class PlaybackService : MediaLibraryService() {

    private var session: MediaLibrarySession? = null
    private var recorder: PlayRecorder? = null
    private lateinit var playlist: Playlist
    private lateinit var sleep: SleepTimer
    private lateinit var positions: PositionKeeper
    private lateinit var restoring: Job
    private lateinit var catalogue: CatalogueItems
    private val scope = MainScope()
    private var showing: Job? = null

    @androidx.annotation.OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val app = application as CimaiseApp
        // Some formats, such as raw AAC, have no index. Without this they could not be seeked.
        val extractors = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
        val sound = SoundProcessor().apply { settings = app.settings.sound.value }
        val player = ExoPlayer.Builder(this, SoundRenderers(this, sound, app.loudness), DefaultMediaSourceFactory(this, extractors))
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
            .setSeekBackIncrementMs(SEEK_BACK_MS)
            .setSeekForwardIncrementMs(SEEK_FORWARD_MS)
            .build()

        recorder = PlayRecorder(player, app.plays, app.scope) { app.autoBackup.saveIfDue() }.also(player::addListener)
        playlist = Playlist(player, app.playlistStore, scope).also(player::addListener)
        var fade = 1f
        fun setVolume() {
            player.volume = fade * app.volume.gain.value
        }
        val sessionPlayer = VolumePlayer(player, app.volume)
        scope.launch { app.volume.gain.collect { setVolume() } }
        scope.launch { app.volume.state.collect { sessionPlayer.update() } }
        scope.launch {
            app.settings.volume.collect {
                app.volume.refresh()
                sessionPlayer.takesButtons = it.inBackground && it.cuts > 1
            }
        }
        val onFade = { new: Float ->
            fade = new
            setVolume()
        }
        sleep = SleepTimer(player, scope, onFade) {
            sound.canMix = it != Sleep.AtEndOfTrack
            session?.sessionExtras = it.toBundle()
        }.also(player::addListener)
        positions = PositionKeeper(player, app.positions, scope, app.scope).also(player::addListener)
        val mood = MoodKeeper(player, playlist, scope) { trackId, heard ->
            withContext(Dispatchers.Default) { app.nextLike(trackId, heard).mapNotNull { it.toMediaItem().withAddress() } }
        }.also(player::addListener)
        scope.launch { app.settings.keepMood.collect { mood.isOn = it } }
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

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = showButtons(mediaItem)

                override fun onEvents(player: Player, events: Player.Events) {
                    if (events.containsAny(
                            Player.EVENT_MEDIA_ITEM_TRANSITION,
                            Player.EVENT_PLAY_WHEN_READY_CHANGED,
                            Player.EVENT_PLAYBACK_STATE_CHANGED,
                        )
                    ) {
                        showInWidget(player.currentMediaItem, player.isOn)
                        sessionPlayer.update()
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

        catalogue = CatalogueItems(app, scope)
        session = MediaLibrarySession.Builder(this, sessionPlayer, SessionCallback())
            .setSessionActivity(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .build()
        showButtons(player.currentMediaItem)
        catalogue.onChange = { session?.notifyChildrenChanged(it, Int.MAX_VALUE, null) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    /** Those of the notification, the lock screen and the car, where Previous and Next give way in a long recording. */
    @androidx.annotation.OptIn(UnstableApi::class)
    private fun showButtons(item: MediaItem?) {
        fun button(icon: Int, command: Int, name: Int) =
            CommandButton.Builder(icon).setPlayerCommand(command).setDisplayName(getString(name))
        val buttons = if (item?.keepsPlace == true) {
            listOf(
                button(CommandButton.ICON_SKIP_BACK_15, Player.COMMAND_SEEK_BACK, R.string.back_15)
                    .setSlots(CommandButton.SLOT_BACK),
                button(CommandButton.ICON_SKIP_FORWARD_30, Player.COMMAND_SEEK_FORWARD, R.string.forward_30)
                    .setSlots(CommandButton.SLOT_FORWARD),
                button(CommandButton.ICON_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS, R.string.previous_track)
                    .setSlots(CommandButton.SLOT_BACK_SECONDARY, CommandButton.SLOT_OVERFLOW),
                button(CommandButton.ICON_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, R.string.next_track)
                    .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW),
            ).map { it.build() }
        } else {
            emptyList()
        }
        session?.takeIf { it.mediaButtonPreferences != buttons }?.setMediaButtonPreferences(buttons)
    }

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
        positions.close()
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
    private inner class SessionCallback : MediaLibrarySession.Callback {
        /**
         * Other apps get the usual controls. The library is for those that Android trusts with the media, such as
         * the car, and editing the playlist by position is for Cimaise's own screens.
         */
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val result = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
            when {
                controller.packageName == packageName -> result.setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                        .add(PlaylistCommands.Move)
                        .add(PlaylistCommands.Insert)
                        .add(PlaylistCommands.Open)
                        .add(PlaylistCommands.SetSleep)
                        .build(),
                )
                controller.isTrusted || session.isAutoCompanionController(controller) -> result.setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS,
                )
                else -> result.setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_UNTRUSTED_SESSION_COMMANDS,
                )
            }
            return result.build()
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            catalogue.showCoversTo(browser.packageName)
            return Futures.immediateFuture(LibraryResult.ofItem(catalogue.root(), params))
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = answer {
            catalogue.find(mediaId)?.let { LibraryResult.ofItem(it, null) }
                ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = answer {
            catalogue.children(parentId)?.let { LibraryResult.ofItemList(it.page(page, pageSize), params) }
                ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> {
            scope.launch { session.notifySearchResultChanged(browser, query, catalogue.search(query).size, params) }
            return Futures.immediateFuture(LibraryResult.ofVoid())
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = answer {
            LibraryResult.ofItemList(catalogue.search(query).page(page, pageSize), params)
        }

        private fun List<MediaItem>.page(page: Int, size: Int): List<MediaItem> {
            val start = (page.toLong() * size).coerceAtMost(this.size.toLong()).toInt()
            return subList(start, (start.toLong() + size).coerceAtMost(this.size.toLong()).toInt())
        }

        private fun <T> answer(find: suspend () -> T): ListenableFuture<T> {
            val answer = SettableFuture.create<T>()
            scope.launch { answer.set(find()) }
            return answer
        }

        /** A choice made in the car or by voice stands for the album or the playlist around it. */
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val item = mediaItems.singleOrNull()?.takeIf { it.mediaId.toLongOrNull() == null }
                ?: return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            val answer = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            scope.launch {
                // Or it would bring back the last playlist in the middle of this one.
                restoring.join()
                val music = catalogue.catalogue()
                val request = item.requestMetadata
                val choice = withContext(Dispatchers.Default) {
                    if (request.searchQuery != null) {
                        music.find(voiceRequest(request.searchQuery, request.extras))
                    } else {
                        music.choose(item.mediaId)
                    }
                }
                if (choice == null) {
                    answer.setException(IllegalArgumentException("Nothing to play"))
                    return@launch
                }
                val start = if (choice.shuffle) choice.tracks.indices.random() else choice.start
                mediaSession.player.shuffleModeEnabled = false
                answer.set(
                    MediaSession.MediaItemsWithStartPosition(
                        choice.tracks.mapNotNull { it.toMediaItem().withAddress() },
                        start,
                        0,
                    ),
                )
                // The session has just set the items. The random order starts from the current one.
                mediaSession.player.shuffleModeEnabled = choice.shuffle
            }
            return answer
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
