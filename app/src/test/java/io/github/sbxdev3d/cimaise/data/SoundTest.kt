package io.github.sbxdev3d.cimaise.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SoundTest {
    @Test
    fun `reads the tags of every format`() {
        assertEquals(0.5f, replayGain(listOf("REPLAYGAIN_TRACK_GAIN" to "-6.02 dB")), 0.001f)
        assertEquals(0.5f, replayGain(listOf("replaygain_track_gain" to " -6,02dB ")), 0.001f)
        // Opus: -2816 / 256 = -11 dB, then 5 dB up.
        assertEquals(decibels(-6f), replayGain(listOf("R128_TRACK_GAIN" to "-2816")), 0.001f)
        assertEquals(decibels(-3f), replayGain(listOf("replaygain_album_gain" to "-3 dB")), 0.001f)
        assertEquals(1f, replayGain(emptyList()), 0f)
        assertEquals(1f, replayGain(listOf("replaygain_track_gain" to "loud")), 0f)
    }

    @Test
    fun `makes a track louder only as far as it has room`() {
        val gain = "replaygain_track_gain" to "+6.02 dB"
        assertEquals(1f, replayGain(listOf(gain)), 0f)
        assertEquals(1.25f, replayGain(listOf(gain, "replaygain_track_peak" to "0.8")), 0.001f)
        assertEquals(2f, replayGain(listOf(gain, "replaygain_track_peak" to "0.1")), 0.001f)
        // Already above the limit: it is not turned down for that.
        assertEquals(1f, replayGain(listOf(gain, "replaygain_track_peak" to "1.3")), 0f)
    }

    @Test
    fun `puts odd settings right`() {
        assertEquals(SoundSettings(), SoundSettings(false, 3, listOf()).checked())
        assertEquals(listOf(12, -12, 1, 0, 0), SoundSettings(equaliser = listOf(40, -99, 1)).checked().equaliser)
    }
}
