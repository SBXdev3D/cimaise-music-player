package io.github.sbxdev3d.cimaise.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class SleepTimerTest {
    @Test
    fun `gets softer only at the end`() {
        assertEquals(1f, fadeVolume(60_000, 10_000))
        assertEquals(1f, fadeVolume(10_000, 10_000))
        assertEquals(0.5f, fadeVolume(5_000, 10_000))
        assertEquals(0f, fadeVolume(-3, 10_000))
    }

    @Test
    fun `counts the minute that has begun`() {
        assertEquals(15, minutesLeft(15 * 60_000))
        assertEquals(15, minutesLeft(14 * 60_000 + 1))
        assertEquals(1, minutesLeft(200))
        assertEquals(1, minutesLeft(-200))
    }
}
