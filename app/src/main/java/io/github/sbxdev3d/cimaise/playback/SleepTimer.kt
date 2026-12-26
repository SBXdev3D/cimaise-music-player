package io.github.sbxdev3d.cimaise.playback

import android.os.Bundle
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val AT = "sleep_at"
private const val AT_END = "sleep_at_end"

/** When the music is to stop by itself. */
sealed interface Sleep {
    /** [at] is in the time of [SystemClock.elapsedRealtime]. */
    data class At(val at: Long) : Sleep
    data object AtEndOfTrack : Sleep

    companion object {
        fun after(minutes: Int): Sleep = At(SystemClock.elapsedRealtime() + minutes * 60_000L)

        fun fromBundle(bundle: Bundle): Sleep? = when {
            bundle.getBoolean(AT_END) -> AtEndOfTrack
            bundle.containsKey(AT) -> At(bundle.getLong(AT))
            else -> null
        }
    }
}

fun Sleep?.toBundle() = Bundle().also {
    when (this) {
        is Sleep.At -> it.putLong(AT, at)
        Sleep.AtEndOfTrack -> it.putBoolean(AT_END, true)
        null -> Unit
    }
}

/** From 1 down to 0 over the last [fadeMs]. */
internal fun fadeVolume(leftMs: Long, fadeMs: Long): Float = (leftMs.toFloat() / fadeMs).coerceIn(0f, 1f)

/** The part of a minute that is left counts as a minute. */
fun minutesLeft(leftMs: Long): Int = ((leftMs.coerceAtLeast(1) + 59_999) / 60_000).toInt()

/** Stops the music at the time chosen, after making it softer for a few seconds. */
@OptIn(UnstableApi::class)
class SleepTimer(
    private val player: ExoPlayer,
    private val scope: CoroutineScope,
    /** From 1, as usual, to 0. */
    private val onFade: (Float) -> Unit,
    private val onChange: (Sleep?) -> Unit,
) : Player.Listener {

    private var sleep: Sleep? = null
    private var waiting: Job? = null

    /** Whether choosing another track turns the timer off. */
    private var onlyThisTrack = false

    /** Unless the timer is already on. */
    fun stopAfterThisTrack() {
        if (sleep != null) return
        set(Sleep.AtEndOfTrack)
        onlyThisTrack = true
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (onlyThisTrack) set(null)
    }

    fun set(new: Sleep?) {
        onlyThisTrack = false
        waiting?.cancel()
        waiting = null
        onFade(1f)
        player.pauseAtEndOfMediaItems = new == Sleep.AtEndOfTrack
        sleep = new
        onChange(new)
        if (new is Sleep.At) waiting = scope.launch { stopAt(new.at) }
    }

    private suspend fun stopAt(at: Long) {
        while (true) {
            val left = at - SystemClock.elapsedRealtime()
            if (left <= 0) break
            onFade(fadeVolume(left, FADE_MS))
            delay(if (left > FADE_MS) left - FADE_MS else FADE_STEP_MS)
        }
        player.pause()
        waiting = null
        set(null)
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        // The phone was asleep with the music paused when the time came. It must not stop what is played now.
        val at = (sleep as? Sleep.At)?.at ?: return
        if (isPlaying && at <= SystemClock.elapsedRealtime()) set(null)
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) set(null)
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED && sleep == Sleep.AtEndOfTrack) set(null)
    }

    private companion object {
        const val FADE_MS = 10_000L
        const val FADE_STEP_MS = 100L
    }
}
