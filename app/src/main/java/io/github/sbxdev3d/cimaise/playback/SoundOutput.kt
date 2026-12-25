package io.github.sbxdev3d.cimaise.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.Metadata
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import io.github.sbxdev3d.cimaise.data.CROSSFADES
import io.github.sbxdev3d.cimaise.data.replayGain
import java.nio.ByteBuffer

/** Makes the player send its sound through [sound]. */
@OptIn(UnstableApi::class)
class SoundRenderers(context: Context, private val sound: SoundProcessor) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean,
    ): AudioSink = SoundOutput(
        DefaultAudioSink.Builder(context)
            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
            .setAudioProcessors(arrayOf(sound))
            .build(),
        sound,
    )
}

/**
 * How far ahead the player reads. It counts what is kept for the crossfade as sound still to be played, and would
 * wait for it to run down before it reads on. That never happens, so it must read on before only that is left.
 */
@OptIn(UnstableApi::class)
fun loadControl(): LoadControl = DefaultLoadControl.Builder()
    .setBufferDurationsMsForLocalPlayback(
        /* minBufferMs = */ CROSSFADES.max() * 1_000 + SPARE_MS,
        DefaultLoadControl.DEFAULT_MAX_BUFFER_FOR_LOCAL_PLAYBACK_MS,
        DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_FOR_LOCAL_PLAYBACK_MS,
        DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_FOR_LOCAL_PLAYBACK_MS,
    )
    .build()

/** For what the phone itself holds, and for reading the file. */
private const val SPARE_MS = 7_000

/** Tells [sound] which track comes next, and when playing goes on from another place. */
@OptIn(UnstableApi::class)
private class SoundOutput(output: AudioSink, private val sound: SoundProcessor) : ForwardingAudioSink(output) {

    /** Whether the player has moved on to a track whose sound has not come yet. */
    private var movedOn = false

    /** Whether the track was announced, and none of its sound has come yet. */
    private var announced = false

    /**
     * Would play all that is kept for the crossfade. Android 9 still gives a last piece of the old track after
     * this, so it waits until the next one is announced.
     */
    override fun handleDiscontinuity() {
        if (announced) super.handleDiscontinuity() else movedOn = true
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        announced = false
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun configure(config: AudioSink.AudioSinkConfig) {
        val track = config.mediaPeriodId?.periodUid
        if (track != null) {
            sound.announce(
                track,
                replayGain(config.format.metadata.tags()),
                config.format.sampleRate,
                config.format.channelCount,
                config.timeline.albumOf(track),
            )
        }
        super.configure(config)
        announced = true
        if (movedOn) super.handleDiscontinuity()
        movedOn = false
    }

    override fun flush() {
        sound.forget()
        movedOn = false
        super.flush()
    }

    private fun Timeline.albumOf(track: Any): Long? {
        val index = getIndexOfPeriod(track).takeIf { it >= 0 } ?: return null
        val window = getPeriod(index, Timeline.Period()).windowIndex
        return getWindow(window, Timeline.Window()).mediaItem.albumId
    }
}

/** The free tags of a file, however its format writes them. */
@OptIn(UnstableApi::class)
private fun Metadata?.tags(): List<Pair<String, String>> = this?.run {
    (0 until length()).mapNotNull { index ->
        when (val entry = get(index)) {
            is TextInformationFrame -> entry.description?.let { it to entry.values.firstOrNull().orEmpty() }
            is VorbisComment -> entry.key to entry.value
            is InternalFrame -> entry.description to entry.text
            else -> null
        }
    }
}.orEmpty()
