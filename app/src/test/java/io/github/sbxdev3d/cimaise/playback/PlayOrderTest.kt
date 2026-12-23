package io.github.sbxdev3d.cimaise.playback

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class PlayOrderTest {

    @Test
    fun `shuffling starts with the current track and keeps every other one`() {
        repeat(20) { seed ->
            val order = shuffledFrom(first = 3, count = 8, random = Random(seed))
            assertEquals(3, order.first())
            assertEquals((0 until 8).toList(), order.sorted())
        }
        assertEquals(listOf(0), shuffledFrom(first = 0, count = 1).toList())
    }

    @Test
    fun `the play order follows the links between tracks`() {
        val next = mapOf(2 to 0, 0 to 3, 3 to 1)
        assertEquals(listOf(2, 0, 3, 1), playOrder(first = 2, count = 4) { next[it] ?: -1 })
        assertEquals(emptyList<Int>(), playOrder(first = -1, count = 0) { -1 })
    }

    @Test
    fun `a play order that loops stops after every track`() {
        assertEquals(listOf(0, 1, 2), playOrder(first = 0, count = 3) { (it + 1) % 3 })
    }
}
