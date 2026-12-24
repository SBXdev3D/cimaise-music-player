package io.github.sbxdev3d.cimaise.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeTest {
    private fun swiped(offset: Float, velocity: Float) = isSwipedAway(offset, width = 1000, velocity, flick = 1000f)

    @Test
    fun `far enough counts at any speed`() {
        assertTrue(swiped(offset = 500f, velocity = 0f))
        assertTrue(swiped(offset = -500f, velocity = 0f))
        // The speed measured as a finger slows down and lifts can point the wrong way.
        assertTrue(swiped(offset = 500f, velocity = -2000f))
    }

    @Test
    fun `a short move only counts as a flick`() {
        assertFalse(swiped(offset = 200f, velocity = 500f))
        assertTrue(swiped(offset = 200f, velocity = 2000f))
        assertTrue(swiped(offset = -200f, velocity = -2000f))
        assertFalse(swiped(offset = 200f, velocity = -2000f))
    }
}
