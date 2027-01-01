package io.github.sbxdev3d.cimaise.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Adds tracks that sound close to the last one of the playlist, as soon as that one starts. [find] gets its number, and
 * the numbers of those that are already in the playlist.
 */
class MoodKeeper(
    private val player: Player,
    private val playlist: Playlist,
    private val scope: CoroutineScope,
    private val find: suspend (Long, Set<Long>) -> List<MediaItem>,
) : Player.Listener {

    var isOn = false
        set(value) {
            field = value
            check()
        }

    /** Those added are compared with the track that the user chose, so that the mood does not drift away. */
    private var chosen = 0L
    private val added = HashSet<Long>()

    /** Asked once for each track that plays: whoever removes what was added does not want it back. */
    private var hasAsked = false
    private var asking: Job? = null

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        // Another playlist, or the current track was taken out of this one.
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) added.clear()
        hasAsked = false
        asking?.cancel()
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_PLAY_WHEN_READY_CHANGED,
                Player.EVENT_REPEAT_MODE_CHANGED,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
            )
        ) {
            check()
        }
    }

    private fun isLast(): Boolean = isOn && player.repeatMode == Player.REPEAT_MODE_OFF &&
        player.mediaItemCount > 0 && !player.hasNextMediaItem()

    private fun check() {
        val item = player.currentMediaItem ?: return
        // Files opened from another app are not in the library, and have numbers below 0.
        val id = item.mediaId.toLongOrNull()?.takeIf { it > 0 } ?: return
        if (hasAsked || item.keepsPlace || !player.playWhenReady || !isLast()) return
        hasAsked = true
        if (id !in added) {
            chosen = id
            added.clear()
        }
        asking = scope.launch {
            val items = find(chosen, List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId.toLongOrNull() ?: 0 }.toSet())
            // Much can have happened in the meantime, or the music can have come to its end.
            if (!isLast()) {
                hasAsked = false
                return@launch
            }
            items.mapNotNullTo(added) { it.mediaId.toLongOrNull() }
            playlist.insert(items, player.mediaItemCount, playIfEnded = true)
        }
    }
}
