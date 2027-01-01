package io.github.sbxdev3d.cimaise.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

class SoundPrintTest {

    /** Notes of [pitch], struck [tempo] times each minute, with some [noise]. */
    private fun print(pitch: Double, tempo: Double, noise: Double, rate: Int = 44_100, level: Double = 0.3, seed: Int = 1): FloatArray {
        val random = Random(seed)
        val printer = SoundPrinter(rate, 2)
        for (moment in 0 until rate * 20) {
            val time = moment.toDouble() / rate
            val since = time % (60 / tempo)
            val note = (1..5).sumOf { sin(2 * PI * pitch * it * time) / it } * exp(-4 * since)
            val sample = (level * (note + noise * (random.nextDouble() - 0.5) * exp(-20 * since))).toFloat()
            printer.add(sample)
            printer.add(sample)
        }
        return printer.print()!!
    }

    private fun track(id: Long, band: String, title: String = "Track $id") =
        Track(id, title, band, band, "Album", 1, 200_000, number = 1, year = 2020, addedAt = 0)

    @Test
    fun `hears the same at another rate or level`() {
        val one = print(220.0, 120.0, noise = 0.0)
        assertEquals(PRINT_SIZE, one.size)
        for (other in listOf(print(220.0, 120.0, 0.0, level = 0.03), print(220.0, 120.0, 0.0, rate = 88_200))) {
            for (i in one.indices) assertTrue("$i: ${one[i]} ${other[i]}", abs(one[i] - other[i]) < 0.5f + abs(one[i]) * 0.1f)
        }
    }

    @Test
    fun `too short or silent, there is nothing to compare`() {
        assertNull(SoundPrinter(44_100, 1).print())
        assertNull(SoundPrinter(44_100, 1).apply { repeat(44_100 * 20) { add(0f) } }.print())
    }

    @Test
    fun `finds the tracks of the same kind`() {
        val random = Random(3)
        fun near(value: Double) = value * (0.95 + 0.1 * random.nextDouble())
        // Slow and low, quick and noisy, high and even: eight of each.
        val prints = (0L until 24).associateWith {
            when (it / 8) {
                0L -> print(near(110.0), near(60.0), noise = 0.1, seed = it.toInt())
                1L -> print(near(220.0), near(170.0), noise = 4.0, seed = it.toInt())
                else -> print(near(880.0), near(100.0), noise = 0.0, seed = it.toInt())
            }
        }
        val likeness = Likeness(prints)
        for (id in prints.keys) {
            val closest = likeness.closest(id)
            assertEquals(23, closest.size)
            assertTrue("$id: $closest", closest.take(5).all { it / 8 == id / 8 })
        }
        assertEquals(emptyList<Long>(), likeness.closest(99))
        // Never a crash with almost nothing.
        for (count in 0..3) Likeness(prints.filterKeys { it < count }).closest(0)
    }

    @Test
    fun `no band takes over, and no song comes twice`() {
        val one = track(1, "A", "Song")
        val closest = (2L..20).map { track(it, "A") } + track(21, "A", "song") + (22L..60).map { track(it, "B$it") }
        val list = moreLike(one, closest)
        assertEquals(30, list.size)
        assertEquals(listOf(1L, 2, 3, 4, 5, 22), list.take(6).map { it.id })
        assertTrue(list.none { it.id == 21L })
        // With a single band, there is nothing else to play.
        assertEquals((1L..20).toList(), moreLike(one, closest.take(20)).map { it.id })
    }

    @Test
    fun `what follows a playlist was not in it`() {
        val heard = listOf(track(1, "A", "Song"), track(2, "B", "Other"))
        val closest = listOf(track(2, "B", "Other"), track(3, "B", "other")) + (4L..8).map { track(it, "A") } +
            (9L..40).map { track(it, "C$it") }
        assertEquals(listOf(4L, 5) + (9L..16), nextLike(heard[0], closest, heard).map { it.id })
        assertEquals(emptyList<Track>(), nextLike(heard[0], heard, heard))
    }
}
