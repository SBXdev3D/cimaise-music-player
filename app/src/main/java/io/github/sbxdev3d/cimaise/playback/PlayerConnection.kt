package io.github.sbxdev3d.cimaise.playback

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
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

data class PlayerState(
    val queue: List<MediaItem> = emptyList(),
    val index: Int = 0,
    val isPlaying: Boolean = false,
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
        publish(player, queueChanged = events.contains(Player.EVENT_TIMELINE_CHANGED))
    }

    private fun publish(player: Player, queueChanged: Boolean) = _state.update { old ->
        PlayerState(
            queue = if (queueChanged) List(player.mediaItemCount, player::getMediaItemAt) else old.queue,
            index = player.currentMediaItemIndex,
            isPlaying = player.isPlaying,
        )
    }

    fun play(tracks: List<Track>, startIndex: Int = 0) {
        controller?.run {
            setMediaItems(tracks.map(Track::toMediaItem), startIndex, 0)
            prepare()
            play()
        }
    }

    fun togglePlay() {
        controller?.run {
            when {
                isPlaying -> pause()
                playbackState == Player.STATE_ENDED -> {
                    seekToDefaultPosition(0)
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

    fun jumpTo(index: Int) {
        controller?.run {
            seekToDefaultPosition(index)
            prepare()
            play()
        }
    }

    fun remove(index: Int) {
        controller?.removeMediaItem(index)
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
