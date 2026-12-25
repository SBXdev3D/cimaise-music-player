package io.github.sbxdev3d.cimaise.playback

import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import io.github.sbxdev3d.cimaise.data.Play
import io.github.sbxdev3d.cimaise.data.PlayDao
import io.github.sbxdev3d.cimaise.data.countsAsPlay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Measures the time really spent listening to each track, pauses excluded, and saves it. */
class PlayRecorder(
    private val player: Player,
    private val plays: PlayDao,
    private val scope: CoroutineScope,
    private val onSaved: suspend () -> Unit,
) : Player.Listener {

    private var item: MediaItem? = null
    private var startedAt = 0L
    private var listenedMs = 0L
    private var resumedAt: Long? = null

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) resume() else pause()
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        flush()
        item = mediaItem
        if (player.isPlaying) resume()
    }

    /** Saves the current listen if it was long enough, then starts from zero. */
    fun flush() {
        pause()
        val finished = item
        val trackId = finished?.mediaId?.toLongOrNull()
        // Played faster, a track is over sooner.
        val lengthMs = ((finished?.trackDurationMs ?: 0) / player.playbackParameters.speed).toLong()
        if (finished != null && trackId != null && finished.isInLibrary && countsAsPlay(listenedMs, lengthMs)) {
            val play = Play(
                trackId = trackId,
                albumId = finished.albumId,
                band = finished.band,
                startedAt = startedAt,
                listenedMs = listenedMs,
            )
            scope.launch {
                plays.insert(play)
                onSaved()
            }
        }
        listenedMs = 0
        startedAt = 0
    }

    private fun resume() {
        if (resumedAt != null) return
        resumedAt = SystemClock.elapsedRealtime()
        if (startedAt == 0L) startedAt = System.currentTimeMillis()
    }

    private fun pause() {
        resumedAt?.let { listenedMs += SystemClock.elapsedRealtime() - it }
        resumedAt = null
    }
}
