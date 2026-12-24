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

    @Test
    fun `added tracks are heard where they were asked for`() {
        // Tracks 2, 0, 1 are heard in that order. Two more go in the list after track 2, heard second.
        assertEquals(listOf(2, 3, 4, 0, 1), listOf(2, 0, 1).withInserted(place = 3, count = 2, position = 1))
        // One goes first in the list and is heard last.
        assertEquals(listOf(3, 1, 2, 0), listOf(2, 0, 1).withInserted(place = 0, count = 1, position = 3))
    }

    @Test
    fun `moving a track shifts the ones in between`() {
        assertEquals(listOf("b", "c", "a", "d"), listOf("a", "b", "c", "d").moved(0, 2))
        assertEquals(listOf("d", "a", "b", "c"), listOf("a", "b", "c", "d").moved(3, 0))
    }

    @Test
    fun `the time left starts at the current position`() {
        assertEquals(70L, remainingMs(listOf(100, 50, 40), index = 1, positionMs = 20))
        assertEquals(0L, remainingMs(listOf(100), index = 0, positionMs = 120))
        assertEquals(0L, remainingMs(emptyList(), index = 0, positionMs = 0))
    }

    @Test
    fun `copies of a track have their own key`() {
        assertEquals(listOf("7#1", "8#1", "7#2"), rowKeys(listOf("7", "8", "7")))
    }
}
