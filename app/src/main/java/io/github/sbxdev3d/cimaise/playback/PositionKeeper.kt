package io.github.sbxdev3d.cimaise.playback

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import io.github.sbxdev3d.cimaise.data.KeptPosition
import io.github.sbxdev3d.cimaise.data.PositionDao
import io.github.sbxdev3d.cimaise.data.of
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val KEEP_EVERY_MS = 10_000L

/** A track that starts later than this was sent there on purpose. */
private const val AT_START_MS = 1_000L

/** Remembers where the listening of each long recording stopped, and goes on from there. */
@OptIn(UnstableApi::class)
class PositionKeeper(
    private val player: Player,
    private val positions: PositionDao,
    scope: CoroutineScope,
    /** Outlives the service, for the last position. */
    lasting: CoroutineScope,
) : Player.Listener {

    /** Null until they are read. Nothing is kept before, or it could replace the position to go on from. */
    private var known: Map<Long, KeptPosition>? = null

    /** In a line, so that an older position never replaces a newer one. */
    private val writes = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        lasting.launch { for (write in writes) write() }
        scope.launch {
            positions.follow().collect { all ->
                val isFirst = known == null
                known = all.associateBy { it.track.id }
                if (isFirst) goOn()
            }
        }
        scope.launch {
            while (true) {
                delay(KEEP_EVERY_MS)
                if (player.isPlaying) keepCurrent()
            }
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) goOn()
    }

    /** Comes before the change of track, when there is one. */
    override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
        val isSeek = reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
        when {
            reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION -> old.mediaItem?.let(::forget)
            isSeek && old.windowUid == new.windowUid -> new.mediaItem?.let { keep(it, new.positionMs) }
            isSeek || reason == Player.DISCONTINUITY_REASON_REMOVE -> old.mediaItem?.let { keep(it, old.positionMs) }
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (!isPlaying) keepCurrent()
    }

    fun close() {
        keepCurrent()
        writes.close()
    }

    private fun goOn() {
        val item = player.currentMediaItem?.takeIf { it.canBeKept } ?: return
        if (player.currentPosition > AT_START_MS) return
        val position = known?.of(item.toPlayedTrack())?.resumeMs ?: return
        if (position > 0) player.seekTo(position)
    }

    private fun keepCurrent() {
        val item = player.currentMediaItem ?: return
        if (player.playbackState == Player.STATE_ENDED) forget(item) else keep(item, player.currentPosition)
    }

    private fun keep(item: MediaItem, positionMs: Long) {
        val old = known ?: return
        if (!item.canBeKept) return
        val new = KeptPosition(item.toPlayedTrack(), positionMs, System.currentTimeMillis())
        // Only opened: it does not become the last one listened to.
        if (positionMs == old.of(new.track)?.positionMs) return
        known = old + (new.track.id to new)
        writes.trySend { positions.save(listOf(new)) }
    }

    /** Heard to the end. */
    private fun forget(item: MediaItem) {
        val id = item.toPlayedTrack().id
        val old = known ?: return
        if (id !in old) return
        known = old - id
        writes.trySend { positions.forget(id) }
    }

    private val MediaItem.canBeKept get() = keepsPlace && isInLibrary
}
