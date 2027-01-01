package io.github.sbxdev3d.cimaise.data

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val WAIT_US = 10_000L

/** The decoder has stopped answering. */
private const val MAX_WAITS = 1_000

/**
 * Turns a part of an audio file into sound for what [listener] makes, from the rate and the number of channels. [goOn]
 * is asked often, and can throw to stop. Throws [IOException] or a [RuntimeException] when the file cannot be read.
 */
internal fun <T : SoundListener> listen(
    context: Context,
    file: Uri,
    partUs: LongRange,
    goOn: () -> Unit,
    listener: (Int, Int) -> T,
): T {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        extractor.setDataSource(context, file, null)
        val (index, format) = (0 until extractor.trackCount).map { it to extractor.getTrackFormat(it) }
            .firstOrNull { (_, format) -> format.kind.startsWith("audio/") } ?: throw IOException("No sound")
        extractor.selectTrack(index)
        if (partUs.first > 0) extractor.seekTo(partUs.first, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        val decoder = MediaCodec.createDecoderByType(format.kind).also { codec = it }
        decoder.configure(format, null, null, 0)
        decoder.start()

        var heard: T? = null
        var encoding = AudioFormat.ENCODING_PCM_16BIT
        val info = MediaCodec.BufferInfo()
        var allIn = false
        var waits = 0
        while (waits < MAX_WAITS) {
            goOn()
            if (!allIn) {
                val input = decoder.dequeueInputBuffer(0)
                if (input >= 0) {
                    val size = extractor.readSampleData(decoder.getInputBuffer(input)!!, 0)
                    allIn = size < 0 || extractor.sampleTime > partUs.last
                    if (allIn) {
                        decoder.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    } else {
                        decoder.queueInputBuffer(input, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val output = decoder.dequeueOutputBuffer(info, WAIT_US)
            if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val sound = decoder.outputFormat
                encoding = if (sound.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                    sound.getInteger(MediaFormat.KEY_PCM_ENCODING)
                } else {
                    AudioFormat.ENCODING_PCM_16BIT
                }
                // Told again by some decoders, with nothing new.
                if (heard == null) {
                    heard = listener(
                        sound.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                        sound.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                    )
                }
            }
            if (output < 0) {
                waits++
                continue
            }
            waits = 0
            if (info.size > 0) {
                val sound = decoder.getOutputBuffer(output)!!
                sound.position(info.offset).limit(info.offset + info.size)
                val ear = heard ?: throw IOException("No format")
                readSamples(sound, encoding) { ear.add(it) }
            }
            decoder.releaseOutputBuffer(output, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return heard ?: throw IOException("No sound")
        }
        throw IOException("The decoder has stopped")
    } finally {
        codec?.release()
        extractor.release()
    }
}

private val MediaFormat.kind: String get() = getString(MediaFormat.KEY_MIME).orEmpty()

/** Gives each sample of [sound] to [onSample], from -1 to 1. Inline, as there are millions of them. */
internal inline fun readSamples(sound: ByteBuffer, encoding: Int, onSample: (Float) -> Unit) {
    sound.order(ByteOrder.nativeOrder())
    when (encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> while (sound.remaining() >= 2) onSample(sound.short / 32_768f)
        AudioFormat.ENCODING_PCM_FLOAT -> while (sound.remaining() >= 4) onSample(sound.float)
        AudioFormat.ENCODING_PCM_32BIT -> while (sound.remaining() >= 4) onSample(sound.int / 2_147_483_648f)
        AudioFormat.ENCODING_PCM_8BIT -> while (sound.hasRemaining()) onSample(((sound.get().toInt() and 0xFF) - 128) / 128f)
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> while (sound.remaining() >= 3) {
            val low = sound.get().toInt() and 0xFF
            val middle = sound.get().toInt() and 0xFF
            onSample((sound.get().toInt() shl 16 or (middle shl 8) or low) / 8_388_608f)
        }
        else -> throw IOException("Unknown sound")
    }
}
