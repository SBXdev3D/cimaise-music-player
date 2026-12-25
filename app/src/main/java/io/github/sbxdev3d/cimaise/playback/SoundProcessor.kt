package io.github.sbxdev3d.cimaise.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import io.github.sbxdev3d.cimaise.data.SoundSettings
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Changes the sound on its way to the phone: the volume of each track, the crossfade, then the equaliser.
 *
 * For the crossfade, the last seconds are kept back while a track plays. When another one follows, they are mixed
 * with its beginning. Everything but [settings] and [canMix] is used by the player's own thread only.
 */
@OptIn(UnstableApi::class)
class SoundProcessor : BaseAudioProcessor() {

    @Volatile
    var settings = SoundSettings()

    /** False when the music is to stop at the end of the track. */
    @Volatile
    var canMix = true

    private class Announced(val gain: Float, val album: Long?)

    /** The last tracks that were announced, by the player's own name for them. */
    private val announced = LinkedHashMap<Any, Announced>()

    /** The track that is being received. */
    private var current: Any? = null
    private var gain = 1f

    /** Whether what follows can be mixed with the track being played. */
    private var mixNext = false

    /** What is kept back, in a circle: [kept] samples from [first] on. */
    private var ring = FloatArray(0)
    private var first = 0
    private var kept = 0
    private var samplesIn = 0L
    private var releaseKept = false

    /** The end of the track before, for as long as it is being mixed. */
    private var tail = FloatArray(0)
    private var tailPosition = 0

    private var equaliser: Equaliser? = null
    private var equaliserFor: List<Int>? = null

    private var lastFormat = AudioProcessor.AudioFormat.NOT_SET
    private val channels get() = inputAudioFormat.channelCount

    /**
     * Tells which track comes after the sound received so far, just before that sound ends. It can be the track
     * that is already there, told again.
     */
    fun announce(track: Any, gain: Float, sampleRate: Int, channels: Int, album: Long?) {
        announced.remove(track)
        announced[track] = Announced(gain, album)
        if (announced.size > MAX_ANNOUNCED) announced.remove(announced.keys.first())
        val sameAlbum = album != null && album == announced[current]?.album
        mixNext = canMix && track != current && !sameAlbum && settings.crossfadeSeconds > 0 &&
            sampleRate == inputAudioFormat.sampleRate && channels == inputAudioFormat.channelCount
    }

    /** Playing goes on from another place, so nothing is left to be mixed. */
    fun forget() {
        mixNext = false
        kept = 0
        samplesIn = 0
        tail = FloatArray(0)
        tailPosition = 0
        equaliserFor = null
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        streamMetadata.periodUid?.let {
            current = it
            gain = announced[it]?.gain ?: 1f
        }
        mixNext = false
        releaseKept = false
        first = 0
        kept = 0
        samplesIn = 0
        tailPosition = 0
        val size = settings.crossfadeSeconds * inputAudioFormat.sampleRate * channels
        if (ring.size != size) ring = FloatArray(size.coerceAtLeast(0))
        // Its sound goes on when a track follows another.
        if (inputAudioFormat != lastFormat) equaliserFor = null
        lastFormat = inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val samples = inputBuffer.remaining() / 2
        if (samples == 0) return
        prepareEqualiser()
        val volume = if (settings.sameVolume) gain else 1f
        // Kept back little by little, so that the music starts at once.
        val limit = ((samplesIn + samples) / channels / 2 * channels).coerceAtMost(ring.size.toLong()).toInt()
        val output = replaceOutputBuffer((samples - (limit - kept)) * 2)
        repeat(samples) {
            val sample = mix(inputBuffer.short * volume)
            if (limit == 0) {
                output.write(sample)
            } else {
                if (kept == limit) output.write(takeKept())
                ring[(first + kept) % ring.size] = sample
                kept++
            }
        }
        samplesIn += samples
        output.flip()
    }

    override fun onQueueEndOfStream() {
        if (mixNext && kept > 0) {
            tail = FloatArray(kept) { takeKept() }
            tailPosition = 0
        } else {
            releaseKept = true
        }
    }

    override fun getOutput(): ByteBuffer {
        val output = super.getOutput()
        if (output.hasRemaining() || !releaseKept || kept == 0) return output
        prepareEqualiser()
        val rest = replaceOutputBuffer(kept * 2)
        while (kept > 0) rest.write(takeKept())
        rest.flip()
        return super.getOutput()
    }

    override fun isEnded(): Boolean = super.isEnded() && (!releaseKept || kept == 0)

    override fun onReset() {
        forget()
        announced.clear()
        current = null
        ring = FloatArray(0)
        lastFormat = AudioProcessor.AudioFormat.NOT_SET
    }

    private fun takeKept(): Float {
        val sample = ring[first]
        first = (first + 1) % ring.size
        kept--
        return sample
    }

    /** Both parts together sound as loud as one track. */
    private fun mix(sample: Float): Float {
        if (tailPosition >= tail.size) return sample
        val angle = tailPosition / channels * channels / tail.size.toFloat() * (PI / 2).toFloat()
        val mixed = sample * sin(angle) + tail[tailPosition++] * cos(angle)
        if (tailPosition == tail.size) {
            tail = FloatArray(0)
            tailPosition = 0
        }
        return mixed
    }

    private fun prepareEqualiser() {
        val gains = settings.equaliser
        if (gains == equaliserFor) return
        equaliserFor = gains
        equaliser = if (gains.all { it == 0 }) null else Equaliser(gains, inputAudioFormat.sampleRate, channels)
    }

    /** Buffers start with the first channel, and hold whole moments. */
    private fun ByteBuffer.write(sample: Float) {
        val heard = equaliser?.process(sample, position() / 2 % channels) ?: sample
        putShort(heard.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
    }

    private companion object {
        const val MAX_ANNOUNCED = 8
    }
}
