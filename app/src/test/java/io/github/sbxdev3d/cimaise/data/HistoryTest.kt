package io.github.sbxdev3d.cimaise.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Month
import java.time.ZoneId

class HistoryTest {
    private val paris = ZoneId.of("Europe/Paris")

    private fun track(id: Long, album: Long, band: String) =
        Track(id, "Track $id", band, band, "Album $album", album, 200_000, id.toInt(), 2020, 0)

    private val library = Library(
        albums = listOf(
            Album(1, "Album 1", "A", 2020, 0, listOf(track(11, 1, "A"), track(12, 1, "A"))),
            Album(2, "Album 2", "B", 2020, 0, listOf(track(21, 2, "B"))),
        ),
        bands = listOf(Band("A", emptyList()), Band("B", emptyList())),
    )

    private fun play(track: Long, album: Long, band: String, at: String, minutes: Int) =
        Play(0, track, album, band, LocalDateTime.parse(at).atZone(paris).toInstant().toEpochMilli(), minutes * 60_000L)

    @Test
    fun `periods follow each other`() {
        val month = Period.month(LocalDate.of(2024, 2, 17))
        assertEquals(29, month.parts)
        assertEquals(LocalDate.of(2024, 3, 1), month.next.start)
        assertEquals(LocalDate.of(2024, 1, 1), month.previous.start)
        assertEquals(LocalDate.of(2023, 1, 1), Period.year(LocalDate.of(2024, 2, 17)).previous.start)
    }

    @Test
    fun `adds up a month, day by day`() {
        val month = Period.month(LocalDate.of(2026, 3, 1))
        val plays = listOf(
            play(11, 1, "A", "2026-03-01T00:05:00", 3),
            play(11, 1, "A", "2026-03-31T23:59:00", 3),
            play(12, 1, "A", "2026-03-31T12:00:00", 2),
            play(21, 2, "B", "2026-03-10T12:00:00", 20),
            play(99, 9, "Gone", "2026-03-10T13:00:00", 1),
        )
        val result = listening(month, plays, library, paris)
        assertEquals(29 * 60_000L, result.totalMs)
        assertEquals(31, result.parts.size)
        assertEquals(listOf(3L, 21L, 5L), listOf(0, 9, 30).map { result.parts[it] / 60_000 })
        assertEquals("by time, without what is gone", listOf(2L, 1L), result.albums.map { it.item.id })
        assertEquals(listOf("B", "A"), result.bands.map { it.item.name })
        assertEquals("by listens, then time", listOf(11L, 21L, 12L), result.tracks.map { it.item.id })
        assertEquals(2, result.tracks.first().listens)
    }

    @Test
    fun `looks back on a year`() {
        val year = Period.year(LocalDate.of(2026, 1, 1))
        val plays = listOf(
            play(11, 1, "A", "2026-01-01T00:00:00", 3),
            // The clocks change on 29 March: the days still follow each other.
            play(11, 1, "A", "2026-03-28T23:30:00", 3),
            play(11, 1, "A", "2026-03-29T12:00:00", 3),
            play(21, 2, "B", "2026-03-30T00:10:00", 3),
            play(21, 2, "B", "2026-12-31T23:59:00", 5),
        )
        val first = listOf(
            AlbumFirst(1, play(11, 1, "A", "2025-12-31T23:59:00", 3).startedAt),
            AlbumFirst(2, plays[3].startedAt),
        )
        val review = review(year, plays, first, library, paris)!!
        assertEquals(5, review.dayCount)
        assertEquals(3, review.longestRun)
        assertEquals(Month.MARCH, review.busiestMonth)
        assertEquals(2, review.trackCount)
        assertEquals(2, review.albumCount)
        assertEquals(1, review.newAlbumCount)
        assertNull(review(year, emptyList(), first, library, paris))
    }

    @Test
    fun `proposes the review in December and January`() {
        assertEquals(2026, reviewYear(LocalDate.of(2026, 12, 1))?.start?.year)
        assertEquals(2026, reviewYear(LocalDate.of(2027, 1, 31))?.start?.year)
        assertNull(reviewYear(LocalDate.of(2027, 2, 1)))
    }
}
