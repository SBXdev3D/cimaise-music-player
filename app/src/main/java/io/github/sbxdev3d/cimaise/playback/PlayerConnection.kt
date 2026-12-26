package io.github.sbxdev3d.cimaise.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import io.github.sbxdev3d.cimaise.data.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import java.util.concurrent.ExecutionException
import kotlin.random.Random

data class PlayerState(
    /** False until the service has answered, when an empty queue says nothing yet. */
    val connected: Boolean = false,
    /** In the order the tracks are played, so shuffled when [shuffle] is on. */
    val queue: List<MediaItem> = emptyList(),
    /** The place of each track of [queue] in the player's own list, which shuffling leaves as it was. */
    val order: List<Int> = emptyList(),
    val index: Int = 0,
    val isPlaying: Boolean = false,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    @param:Player.RepeatMode val repeat: Int = Player.REPEAT_MODE_OFF,
    val sleep: Sleep? = null,
    val speed: Float = 1f,
) {
    val current: MediaItem? get() = queue.getOrNull(index)
}

/** A track taken out of the playlist: its place in what was heard, and in the unshuffled list. */
data class RemovedTrack(val item: MediaItem, val index: Int, val place: Int)

/** The screens' link to [PlaybackService]. */
class PlayerConnection(context: Context) : Player.Listener {

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state

    private var controller: MediaController? = null
    private val connection: ListenableFuture<MediaController> = MediaController.Builder(
        context,
        SessionToken(context, ComponentName(context, PlaybackService::class.java)),
    ).setListener(
        object : MediaController.Listener {
            override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
                _state.update { it.copy(sleep = Sleep.fromBundle(extras)) }
            }
        },
    ).buildAsync()

    init {
        connection.addListener(::onConnected, ContextCompat.getMainExecutor(context))
    }

    private fun onConnected() {
        if (connection.isCancelled) return
        val connected = try {
            connection.get()
        } catch (_: ExecutionException) {
            return
        }
        // Before the state is published: what waits for the connection uses it at once.
        controller = connected
        connected.addListener(this)
        _state.update { it.copy(sleep = Sleep.fromBundle(connected.sessionExtras)) }
        publish(connected, queueChanged = true)
    }

    override fun onEvents(player: Player, events: Player.Events) {
        publish(
            player,
            queueChanged = events.containsAny(
                Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
            ),
        )
    }

    private fun publish(player: Player, queueChanged: Boolean) = _state.update { old ->
        val shuffle = player.shuffleModeEnabled
        val order = if (queueChanged) {
            player.currentTimeline.playOrder(shuffle)
        } else {
            old.order
        }
        PlayerState(
            connected = true,
            queue = if (queueChanged) order.map(player::getMediaItemAt) else old.queue,
            order = order,
            index = order.indexOf(player.currentMediaItemIndex).coerceAtLeast(0),
            isPlaying = player.isPlaying,
            // The player only knows the length once it has opened the file.
            durationMs = player.duration.takeIf { it != C.TIME_UNSET }
                ?: player.currentMediaItem?.trackDurationMs ?: 0,
            shuffle = shuffle,
            repeat = player.repeatMode,
            sleep = old.sleep,
            speed = player.playbackParameters.speed,
        )
    }

    /** Moves on by itself between two reads, so screens ask for it as often as they need. */
    val positionMs: Long get() = controller?.currentPosition ?: 0

    /** Plays [tracks] in the order given. */
    fun play(tracks: List<Track>, startIndex: Int = 0) {
        controller?.run {
            shuffleModeEnabled = false
            setMediaItems(tracks.map(Track::toMediaItem), startIndex, 0)
            prepare()
            play()
        }
    }

    /** Plays [tracks] in a random order. Turning shuffle off later brings back the order given. */
    fun shuffle(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        play(tracks, Random.nextInt(tracks.size))
        controller?.shuffleModeEnabled = true
    }

    fun toggleShuffle() {
        controller?.run { shuffleModeEnabled = !shuffleModeEnabled }
    }

    /** Off, then all tracks, then this track only. */
    fun nextRepeatMode() {
        controller?.run {
            repeatMode = when (repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs)
    }

    fun togglePlay() {
        controller?.run {
            when {
                isPlaying -> pause()
                playbackState == Player.STATE_ENDED -> {
                    seekToDefaultPosition(currentTimeline.getFirstWindowIndex(shuffleModeEnabled))
                    play()
                }
                else -> {
                    prepare()
                    play()
                }
            }
        }
    }

    fun next() {
        controller?.seekToNextMediaItem()
    }

    /** Goes back to the start of the track, or to the track before within its first seconds. */
    fun previous() {
        controller?.seekToPrevious()
    }

    fun back15() {
        controller?.seekBack()
    }

    fun forward30() {
        controller?.seekForward()
    }

    fun jumpTo(index: Int) {
        val position = state.value.order.getOrNull(index) ?: return
        controller?.run {
            // The book being listened to does not start again.
            if (position != currentMediaItemIndex || currentMediaItem?.keepsPlace != true) seekToDefaultPosition(position)
            prepare()
            play()
        }
    }

    /** Returns what [undo] needs to put the track back. */
    fun remove(index: Int): RemovedTrack? {
        val old = state.value
        val place = old.order.getOrNull(index) ?: return null
        controller?.removeMediaItem(place)
        return RemovedTrack(old.queue[index], index, place)
    }

    fun undo(removed: RemovedTrack) =
        insert(listOf(removed.item), removed.index, removed.place, playIfEnded = false)

    fun move(from: Int, to: Int) {
        controller?.sendCustomCommand(PlaylistCommands.Move, PlaylistCommands.move(from, to))
    }

    /** Plays [track] at once, inside the playlist. Returns when the screens can show it. */
    suspend fun open(track: Track) {
        state.first { it.connected }
        val item = track.toMediaItem()
        controller?.sendCustomCommand(PlaylistCommands.Open, PlaylistCommands.open(item))
        state.first { it.current?.mediaId == item.mediaId }
    }

    /** Takes a track that was deleted out of the playlist. */
    fun removeAll(trackId: Long) {
        controller?.run {
            for (place in mediaItemCount - 1 downTo 0) {
                if (getMediaItemAt(place).mediaId == trackId.toString()) removeMediaItem(place)
            }
        }
    }

    /** Adds [tracks] after the current one, or plays them if the playlist is empty. */
    fun playNext(tracks: List<Track>) {
        if (state.value.queue.isEmpty()) play(tracks) else insert(tracks.map(Track::toMediaItem), state.value.index + 1)
    }

    /** Adds [tracks] at the end. An empty playlist waits for Play. */
    fun add(tracks: List<Track>) {
        val empty = state.value.queue.isEmpty()
        if (empty) controller?.pause()
        insert(tracks.map(Track::toMediaItem), state.value.queue.size, playIfEnded = !empty)
    }

    private fun insert(items: List<MediaItem>, position: Int, place: Int? = null, playIfEnded: Boolean = true) {
        controller?.sendCustomCommand(
            PlaylistCommands.Insert,
            PlaylistCommands.insert(items, position, place, playIfEnded),
        )
    }

    fun setSleep(sleep: Sleep?) {
        controller?.sendCustomCommand(PlaylistCommands.SetSleep, sleep.toBundle())
    }

    fun setSpeed(speed: Float) {
        controller?.setPlaybackSpeed(speed)
    }

    fun clear() {
        controller?.clearMediaItems()
    }

    fun release() {
        controller?.removeListener(this)
        controller = null
        MediaController.releaseFuture(connection)
    }
}
