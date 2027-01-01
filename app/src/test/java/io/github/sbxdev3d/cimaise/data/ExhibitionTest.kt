package io.github.sbxdev3d.cimaise.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ExhibitionTest {
    @Test
    fun `the wall goes on without end, in both directions`() {
        for (plan in listOf(WallPlan.Side, WallPlan.Upper, WallPlan.Lower)) {
            assertEquals(0, plan.start(0))
            assertEquals(0, plan.picture(0))
            for (place in -20..200) {
                assertEquals(plan.hanging(place).width + WallPlan.GAP, plan.start(place + 1) - plan.start(place))
                assertEquals(plan.hanging(place).pictures, plan.picture(place + 1) - plan.picture(place))
            }
        }
    }

    @Test
    fun `the clock can be read wherever the wall rests`() {
        val plan = WallPlan.Side
        for (width in listOf(800f, 850f, 915f, 1000f)) {
            for (place in 0..12) {
                val left = WallPlan.margin(width) - plan.start(place)
                val clocks = (place - 2..place + 6).filter { plan.hanging(it) == Hanging.Medium }.map { plan.start(it) + left }
                assertTrue("$width at $place: $clocks", clocks.any { it >= 0 && it + 150 <= width })
            }
        }
    }

    @Test
    fun `everything moves, a little at a time`() {
        val places = (0L..2_000L).map(::drift)
        for ((a, b) in places.zipWithNext()) {
            assertEquals(1, abs(a.first - b.first))
            assertEquals(1, abs(a.second - b.second))
        }
        assertTrue(places.all { (x, y) -> abs(x) <= 6 && abs(y) <= 5 })
        assertTrue(places.toSet().size > 50)
    }
}
