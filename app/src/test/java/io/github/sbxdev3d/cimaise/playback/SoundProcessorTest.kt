package io.github.sbxdev3d.cimaise.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import io.github.sbxdev3d.cimaise.data.SoundSettings
import io.github.sbxdev3d.cimaise.data.decibels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class SoundProcessorTest {
    private val rate = 1_000
    private val sound = SoundProcessor()

    private fun begin(settings: SoundSettings, track: Any = "a", gain: Float = 1f) {
        sound.settings = settings
        sound.announce(track, gain, rate, 2, album = 1)
        sound.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT))
        flush(track)
    }

    private fun flush(track: Any) =
        sound.flush(AudioProcessor.StreamMetadata.Builder().setPeriodUid(track).build())

    /** Sends the sound in uneven pieces, as decoders do. */
    private fun send(samples: List<Int>): List<Int> = samples.chunked(74).flatMap { piece ->
        val buffer = ByteBuffer.allocateDirect(piece.size * 2).order(ByteOrder.nativeOrder())
        piece.forEach { buffer.putShort(it.toShort()) }
        buffer.flip()
        sound.queueInput(buffer)
        assertEquals(0, buffer.remaining())
        read()
    }

    private fun read(): List<Int> = sound.output.let { out -> List(out.remaining() / 2) { out.short.toInt() } }

    private fun end(): List<Int> {
        sound.queueEndOfStream()
        return read().also { assertTrue(sound.isEnded) }
    }

    private fun next(track: Any, gain: Float = 1f, sampleRate: Int = rate, sameAlbum: Boolean = false): List<Int> {
        sound.announce(track, gain, sampleRate, 2, if (sameAlbum) 1 else 2)
        return end().also { flush(track) }
    }

    /** Left goes up, right goes down, so that a mix-up of the two shows. */
    private fun steps(count: Int) = (0 until count).flatMap { listOf(it, -it) }

    private fun flat(seconds: Int, level: Int = 10_000) = List(seconds * rate * 2) { level }

    @Test
    fun `leaves the sound as it is when everything is off`() {
        begin(SoundSettings(), gain = 0.5f)
        assertEquals(steps(3_000), send(steps(3_000)) + end())
    }

    @Test
    fun `gives each track its own volume, from its first moment`() {
        begin(SoundSettings(sameVolume = true), gain = 0.5f)
        assertEquals(flat(1, 5_000), send(flat(1)) + next("b", gain = 0.25f))
        assertEquals(flat(1, 2_500), send(flat(1)) + end())
    }

    @Test
    fun `loses nothing at the end when no other track follows`() {
        begin(SoundSettings(crossfadeSeconds = 2))
        val heard = send(steps(9_000))
        assertEquals(2 * rate * 2, 18_000 - heard.size)
        assertEquals(steps(9_000), heard + end())
        // Shorter than the crossfade, too.
        begin(SoundSettings(crossfadeSeconds = 8))
        assertEquals(steps(700), send(steps(700)) + end())
    }

    @Test
    fun `starts at once, whatever the crossfade`() {
        begin(SoundSettings(crossfadeSeconds = 8))
        assertTrue(send(steps(100)).size >= 90)
    }

    @Test
    fun `mixes the end of a track with the next`() {
        begin(SoundSettings(crossfadeSeconds = 2))
        val first = send(flat(10)) + next("b")
        assertEquals(flat(8), first)
        val second = send(List(20_000) { if (it % 2 == 0) 10_000 else 0 }) + end()
        assertEquals("the end and the start are heard together", 20_000, second.size)
        assertEquals(10_000, second[1])
        // Halfway through both are at 71 %.
        assertEquals(14_142, second[2_000], 30)
        assertEquals(7_071, second[2_001], 30)
        assertEquals(0, second[4_001])
        assertTrue(second.drop(4_000).filterIndexed { i, _ -> i % 2 == 0 }.all { it == 10_000 })
    }

    private fun assertEquals(expected: Int, actual: Int, within: Int) = assertTrue("$actual", abs(expected - actual) <= within)

    @Test
    fun `does not mix an album, other kinds of sound, or a last track`() {
        for (follow in listOf<() -> List<Int>>(
            { next("b", sameAlbum = true) },
            { next("b", sampleRate = 48_000) },
            { sound.canMix = false; next("b").also { sound.canMix = true } },
        )) {
            begin(SoundSettings(crossfadeSeconds = 2))
            assertEquals(steps(9_000), send(steps(9_000)) + follow())
            assertEquals(steps(500), send(steps(500)) + end())
        }
    }

    @Test
    fun `mixes once when a track is announced twice`() {
        begin(SoundSettings(crossfadeSeconds = 2))
        val first = send(flat(10))
        sound.announce("b", 1f, rate, 2, album = 2)
        assertEquals(flat(8), first + next("b"))
        assertEquals(20_000, (send(flat(10)) + end()).size)
    }

    @Test
    fun `does not mix a track with itself when it is announced again`() {
        begin(SoundSettings(crossfadeSeconds = 2))
        val first = send(steps(5_000)) + next("a", sameAlbum = true)
        assertEquals(steps(5_000), first)
        assertEquals(steps(5_000), send(steps(5_000)) + end())
        // The same, for a file whose album is not known.
        sound.announce("c", 1f, rate, 2, album = null)
        flush("c")
        val again = send(steps(5_000))
        sound.announce("c", 1f, rate, 2, album = null)
        assertEquals(steps(5_000), again + end())
    }

    @Test
    fun `forgets what was kept when playing goes on elsewhere`() {
        begin(SoundSettings(crossfadeSeconds = 2))
        send(flat(10))
        next("b")
        sound.forget()
        flush("c")
        assertEquals(steps(3_000), send(steps(3_000)) + end())
    }

    @Test
    fun `goes on after forgetting, even in the middle of a sound`() {
        begin(SoundSettings(crossfadeSeconds = 2))
        send(flat(10))
        sound.forget()
        assertEquals(steps(3_000), send(steps(3_000)) + end())
    }

    @Test
    fun `the equaliser changes only its own part of the sound`() {
        fun loudness(hertz: Int, gains: List<Int>): Float {
            val filter = Equaliser(gains, 44_100, 2)
            val heard = List(44_100) { filter.process(sin(2 * PI * hertz * it / 44_100).toFloat(), 0) }
            return heard.drop(22_050).maxOf { abs(it) }
        }
        val less = listOf(0, 0, -12, 0, 0)
        assertEquals(decibels(-12f), loudness(910, less), 0.02f)
        assertEquals(1f, loudness(60, less), 0.03f)
        assertEquals(1f, loudness(14_000, less), 0.03f)
        // Raising one part lowers the others instead, so that nothing is too loud for the phone.
        val more = listOf(12, 0, 0, 0, 0)
        assertEquals(1f, loudness(60, more), 0.02f)
        assertEquals(decibels(-12f), loudness(3_600, more), 0.02f)
    }

    @Test
    fun `is never too loud`() {
        begin(SoundSettings(crossfadeSeconds = 2, equaliser = listOf(-3, 4, -3, 4, -3)))
        val heard = send(flat(5, 32_767)) + next("b") + send(flat(5, 32_767)) + end()
        assertTrue(heard.all { it in 0..32_767 || it < 0 && it > -20_000 })
    }
}
