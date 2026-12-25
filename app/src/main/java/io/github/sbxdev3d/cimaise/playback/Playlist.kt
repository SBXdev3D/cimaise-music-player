package io.github.sbxdev3d.cimaise.playback

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import io.github.sbxdev3d.cimaise.data.PlaylistStore
import io.github.sbxdev3d.cimaise.data.SavedPlaylist
import io.github.sbxdev3d.cimaise.data.SavedPosition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

private const val SAVE_EVERY_MS = 3_000L
private const val ASK_AGAIN_MS = 500L
private const val ASK_AGAIN_TIMES = 6

/** The errors of [PlaybackException] about reading, understanding or decoding a file. */
private val FILE_ERRORS =
    PlaybackException.ERROR_CODE_IO_UNSPECIFIED until PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED

/**
 * Edits the player's list in the order it is heard, shuffled or not, and keeps it saved.
 *
 * Shuffling leaves the list as it was and plays it through a separate order, which only the service can
 * change. Positions here are places in what is heard.
 */
@OptIn(UnstableApi::class)
class Playlist(
    private val player: ExoPlayer,
    private val store: PlaylistStore,
    private val scope: CoroutineScope,
) : Player.Listener {

    /** Nothing is saved before the last playlist is back, or it would be lost. */
    var saving = false

    /** How many more times to ask for the sound when Android refuses it. */
    private var asksLeft = 0
    private var askAgain: Job? = null

    /** Tracks that could not be opened since the last one that played. */
    private var failures = 0

    init {
        scope.launch {
            // The app can be stopped without notice, so the position is also saved while playing.
            while (true) {
                delay(SAVE_EVERY_MS)
                if (player.isPlaying) savePosition()
            }
        }
    }

    fun move(from: Int, to: Int) {
        val places = 0 until player.mediaItemCount
        if (from !in places || to !in places || from == to) return
        if (player.shuffleModeEnabled) setOrder(order().moved(from, to)) else player.moveMediaItem(from, to)
    }

    /**
     * Adds [items] so that they are heard from [position] on. [place] is where they go in the unshuffled
     * list; by default, after the track heard just before.
     */
    fun insert(items: List<MediaItem>, position: Int, place: Int? = null, playIfEnded: Boolean = false) {
        if (items.isEmpty()) return
        val old = order()
        val at = position.coerceIn(0, old.size)
        val target = when {
            !player.shuffleModeEnabled || at == old.size && place == null -> at
            else -> place?.coerceIn(0, old.size) ?: old.getOrNull(at - 1)?.plus(1) ?: 0
        }
        val ended = player.playbackState == Player.STATE_ENDED
        player.addMediaItems(target, items)
        if (player.shuffleModeEnabled) setOrder(old.withInserted(target, items.size, at))
        if (ended && playIfEnded) player.seekToDefaultPosition(target)
    }

    /** Plays [items] at once, after the current track. True when nothing was playing before. */
    fun open(items: List<MediaItem>): Boolean {
        if (items.isEmpty()) return false
        val wasPlaying = player.playWhenReady &&
            (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING)
        val index = player.currentMediaItemIndex
        val position = if (player.mediaItemCount == 0) 0 else order().indexOf(index) + 1
        insert(items, position)
        player.seekToDefaultPosition(if (position == 0) 0 else index + 1)
        player.prepare()
        player.play()
        return !wasPlaying
    }

    fun restore(saved: SavedPlaylist, items: List<MediaItem>) {
        player.repeatMode = saved.repeatMode
        player.shuffleModeEnabled = saved.shuffledOrder.isNotEmpty()
        player.setMediaItems(items, saved.current.index, saved.current.positionMs)
        restoreOrder(saved)
    }

    fun restoreOrder(saved: SavedPlaylist) {
        if (saved.shuffledOrder.isNotEmpty()) setOrder(saved.shuffledOrder)
    }

    /**
     * Android 15 refuses the sound to an app that it has only just started, from a headphone button for
     * example, and the player pauses. A moment later it accepts.
     */
    fun insistOnPlaying() {
        asksLeft = ASK_AGAIN_TIMES
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        askAgain?.cancel()
        if (playWhenReady || reason != Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS || asksLeft == 0) return
        asksLeft--
        askAgain = scope.launch {
            delay(ASK_AGAIN_MS)
            player.play()
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (!isPlaying) return
        asksLeft = 0
        failures = 0
    }

    /** A file that has left the phone or is damaged does not stop the ones after it. */
    override fun onPlayerError(error: PlaybackException) {
        if (error.errorCode !in FILE_ERRORS || ++failures >= player.mediaItemCount || !player.hasNextMediaItem()) return
        player.seekToNextMediaItem()
        player.prepare()
    }

    fun save() {
        if (!saving) return
        store.save(
            SavedPlaylist(
                trackIds = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId.toLongOrNull() ?: 0 },
                shuffledOrder = if (player.shuffleModeEnabled) order() else emptyList(),
                repeatMode = player.repeatMode,
                current = position(),
            ),
        )
    }

    private fun savePosition() {
        if (saving) store.save(position())
    }

    private fun position() = SavedPosition(
        index = player.currentMediaItemIndex,
        trackId = player.currentMediaItem?.mediaId?.toLongOrNull() ?: 0,
        positionMs = player.currentPosition,
    )

    private fun order(): List<Int> = player.currentTimeline.playOrder(player.shuffleModeEnabled)

    private fun setOrder(order: List<Int>) {
        if (order.size != player.mediaItemCount) return
        player.setShuffleOrder(DefaultShuffleOrder(order.toIntArray(), Random.nextLong()))
    }

    /** Left alone, the player could place the current track last and stop without playing the others. */
    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        if (shuffleModeEnabled && player.mediaItemCount > 0) {
            setOrder(shuffledFrom(player.currentMediaItemIndex, player.mediaItemCount).toList())
        }
    }

    override fun onEvents(player: Player, events: Player.Events) {
        when {
            events.containsAny(
                Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                Player.EVENT_REPEAT_MODE_CHANGED,
            ) -> save()
            events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_POSITION_DISCONTINUITY,
                Player.EVENT_IS_PLAYING_CHANGED,
            ) -> savePosition()
        }
    }
}
