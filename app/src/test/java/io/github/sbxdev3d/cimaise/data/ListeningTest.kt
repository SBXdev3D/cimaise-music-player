package io.github.sbxdev3d.cimaise.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

class ListeningTest {

    private val zone = ZoneId.of("Europe/Paris")
    private val monday = LocalDate.of(2026, 12, 21)

    @Test
    fun `a play needs 30 seconds or half the track`() {
        assertTrue(countsAsPlay(listenedMs = 30_000, durationMs = 240_000))
        assertFalse(countsAsPlay(listenedMs = 29_000, durationMs = 240_000))
        assertTrue(countsAsPlay(listenedMs = 20_000, durationMs = 40_000))
        assertFalse(countsAsPlay(listenedMs = 0, durationMs = 0))
    }

    @Test
    fun `the week starts on the right day`() {
        assertEquals(monday, weekStart(LocalDate.of(2026, 12, 23), DayOfWeek.MONDAY))
        assertEquals(monday, weekStart(monday, DayOfWeek.MONDAY))
        assertEquals(LocalDate.of(2026, 12, 20), weekStart(monday, DayOfWeek.SUNDAY))
    }

    @Test
    fun `listening is added up per local day`() {
        fun at(day: Long, hour: Int) = monday.plusDays(day).atTime(hour, 30).atZone(zone).toInstant().toEpochMilli()
        val totals = dailyTotals(
            listOf(PlayTime(at(0, 0), 1), PlayTime(at(0, 23), 2), PlayTime(at(6, 12), 4), PlayTime(at(7, 0), 8)),
            monday,
            zone,
        )
        assertEquals(listOf(3L, 0L, 0L, 0L, 0L, 0L, 4L), totals)
    }

    @Test
    fun `durations are readable`() {
        assertEquals("6 h 42 min", formatListening(402 * 60_000L))
        assertEquals("48 min", formatListening(48 * 60_000L))
        assertEquals("< 1 min", formatListening(35_000))
        assertEquals("0 min", formatListening(0))
        assertEquals("3:07", formatDuration(187_000))
        assertEquals("1:02:07", formatDuration(3_727_000))
    }
}
