package io.github.sbxdev3d.cimaise.playback

import android.content.ComponentName
import android.content.Context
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
) {
    val current: MediaItem? get() = queue.getOrNull(index)
}

/** The screens' link to [PlaybackService]. */
class PlayerConnection(context: Context) : Player.Listener {

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state

    private var controller: MediaController? = null
    private val connection: ListenableFuture<MediaController> = MediaController.Builder(
        context,
        SessionToken(context, ComponentName(context, PlaybackService::class.java)),
    ).buildAsync()

    init {
        connection.addListener(::onConnected, ContextCompat.getMainExecutor(context))
    }

    private fun onConnected() {
        if (connection.isCancelled) return
        controller = try {
            connection.get()
        } catch (_: ExecutionException) {
            return
        }.also {
            it.addListener(this)
            publish(it, queueChanged = true)
        }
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
            val timeline = player.currentTimeline
            playOrder(timeline.getFirstWindowIndex(shuffle), timeline.windowCount) {
                timeline.getNextWindowIndex(it, Player.REPEAT_MODE_OFF, shuffle)
            }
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

    fun jumpTo(index: Int) {
        val position = state.value.order.getOrNull(index) ?: return
        controller?.run {
            seekToDefaultPosition(position)
            prepare()
            play()
        }
    }

    fun remove(index: Int) {
        val position = state.value.order.getOrNull(index) ?: return
        controller?.removeMediaItem(position)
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
