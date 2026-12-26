package io.github.sbxdev3d.cimaise.data

import android.media.AudioFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/** The tones are those with which broadcasters check their own meters (EBU Tech 3341). */
class LoudnessTest {

    private fun LoudnessMeter.tone(rate: Int, channels: Int, seconds: Int, db: Float) = apply {
        repeat(rate * seconds) { moment ->
            val sample = decibels(db) * sin(2 * PI * 1000 * moment / rate).toFloat()
            repeat(channels) { add(sample) }
        }
    }

    @Test
    fun `measures a tone as the standard asks`() {
        for (rate in listOf(22_050, 44_100, 48_000, 96_000)) {
            for (level in listOf(-23f, -33f)) {
                val meter = LoudnessMeter(rate, 2).tone(rate, 2, seconds = 20, level)
                assertEquals("$rate Hz", level, meter.loudness()!!, 0.1f)
                assertEquals(decibels(level), meter.peak, 0.001f)
            }
        }
    }

    @Test
    fun `quiet parts and pauses do not count`() {
        val meter = LoudnessMeter(48_000, 2)
        for ((seconds, level) in listOf(10 to -72f, 10 to -36f, 60 to -23f, 10 to -36f, 10 to -72f)) {
            meter.tone(48_000, 2, seconds, level)
        }
        assertEquals(-23f, meter.loudness()!!, 0.1f)
    }

    @Test
    fun `one channel sounds as loud as the same on both sides`() {
        assertEquals(-23f, LoudnessMeter(44_100, 1).tone(44_100, 1, seconds = 5, -23f).loudness()!!, 0.1f)
    }

    @Test
    fun `silence has no loudness`() {
        assertNull(LoudnessMeter(44_100, 2).loudness())
        assertNull(LoudnessMeter(44_100, 2).apply { repeat(441_000) { add(0f) } }.loudness())
    }

    @Test
    fun `brings tracks to one level, for as far as they have room`() {
        assertEquals(decibels(-10f), measuredGain(-8f, 1f), 0.001f)
        assertEquals(2f, measuredGain(-30f, 0.5f), 0.001f)
        assertEquals(1f, measuredGain(-30f, 1f), 0.001f)
        // The file's own tags come first.
        assertEquals(1f, replayGain(listOf("replaygain_track_gain" to "0 dB"), measured = 0.5f), 0f)
        assertEquals(0.5f, replayGain(emptyList(), measured = 0.5f), 0f)
    }

    @Test
    fun `reads back what it wrote, and nothing else`() {
        for (found in listOf(Measured(12, -9.5f, 0.98f), Measured(0, null, 0f))) {
            assertEquals(7L to found, Measured.fromLine(found.toLine(7)))
        }
        for (line in listOf("", "7 12", "7 12 x 1.0", "a 12 -9.5 1.0")) assertNull(line, Measured.fromLine(line))
    }

    @Test
    fun `reads every kind of sample`() {
        fun read(encoding: Int, size: Int, write: ByteBuffer.() -> Unit): List<Float> = buildList {
            readSamples(ByteBuffer.allocate(size).order(ByteOrder.nativeOrder()).apply(write).apply { flip() }, encoding) { add(it) }
        }
        val expected = listOf(0.5f, -1f)
        assertEquals(expected, read(AudioFormat.ENCODING_PCM_16BIT, 4) { putShort(16_384).putShort(-32_768) })
        assertEquals(expected, read(AudioFormat.ENCODING_PCM_FLOAT, 8) { putFloat(0.5f).putFloat(-1f) })
        assertEquals(expected, read(AudioFormat.ENCODING_PCM_32BIT, 8) { putInt(1 shl 30).putInt(Int.MIN_VALUE) })
        assertEquals(expected, read(AudioFormat.ENCODING_PCM_8BIT, 2) { put(192.toByte()).put(0) })
        assertEquals(expected, read(AudioFormat.ENCODING_PCM_24BIT_PACKED, 6) { put(byteArrayOf(0, 0, 0x40, 0, 0, 0x80.toByte())) })
    }
}
