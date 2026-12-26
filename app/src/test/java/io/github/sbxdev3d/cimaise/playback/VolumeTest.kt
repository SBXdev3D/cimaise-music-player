package io.github.sbxdev3d.cimaise.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeTest {

    @Test
    fun `every level is found again from the step of the phone and the part`() {
        for (cuts in listOf(1, 2, 4, 8)) {
            for (level in 0..15 * cuts) assertEquals(level, phoneVolume(level, cuts).level(cuts))
        }
    }

    @Test
    fun `the phone is never set below what is wanted, nor a whole step above`() {
        assertEquals(PhoneVolume(0, 0f), phoneVolume(0, 4))
        assertEquals(PhoneVolume(1, 0.75f), phoneVolume(1, 4))
        assertEquals(PhoneVolume(1, 0f), phoneVolume(4, 4))
        assertEquals(PhoneVolume(2, 0.75f), phoneVolume(5, 4))
        assertEquals(PhoneVolume(15, 0f), phoneVolume(60, 4))
    }

    @Test
    fun `a silent phone is at zero, and sound is never at zero`() {
        assertEquals(0, PhoneVolume(0, 0.5f).level(4))
        // The part comes from smaller steps, chosen earlier.
        assertEquals(1, PhoneVolume(1, 0.875f).level(4))
        assertEquals(1, PhoneVolume(1, 0.875f).level(1))
    }

    @Test
    fun `each level is louder than the one before`() {
        // Uneven, as on a phone.
        val phone = listOf(Float.NEGATIVE_INFINITY, -58f, -45f, -36f, -30f, -24f)
        fun db(level: Int): Float {
            val (index, part) = phoneVolume(level, 4)
            return phone[index] - part * stepDb(index, phone[index], phone.getOrNull(index - 1))
        }
        for (level in 2..20) assertTrue("level $level", db(level) > db(level - 1))
        // Half of the way from one step of the phone to the next.
        assertEquals(-33f, db(14), 0.01f)
    }

    @Test
    fun `a step has a usual size when Android does not tell`() {
        assertEquals(3f, stepDb(5, null, null))
        assertEquals(3f, stepDb(5, 0f, 0f))
        assertEquals(3f, stepDb(5, Float.NaN, -3f))
        assertEquals(12f, stepDb(1, -40f, -758f))
        assertEquals(12f, stepDb(2, -20f, -60f))
    }
}
