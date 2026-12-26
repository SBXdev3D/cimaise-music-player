package io.github.sbxdev3d.cimaise.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PositionsTest {
    private fun chapter(id: Long, title: String = "Chapter $id", minutes: Long = 12, spoken: Boolean = true) = Track(
        id, title, "Ines Marlow", "Ines Marlow", "The Salt Road", 7, minutes * 60_000, id.toInt(), 0, 0, isSpoken = spoken,
    )

    private fun kept(track: Track, positionMs: Long, savedAt: Long) = KeptPosition(PlayedTrack(track), positionMs, savedAt)
    private fun List<KeptPosition>.byId() = associateBy { it.track.id }

    @Test
    fun `keeps the place in books and long recordings, not in songs`() {
        assertTrue(chapter(1).keepsPlace)
        assertFalse(chapter(1, spoken = false).keepsPlace)
        assertTrue(chapter(1, spoken = false, minutes = 45).keepsPlace)
        assertTrue(chapter(1, spoken = false).copy(genres = listOf("Audio Book")).keepsPlace)
        assertTrue(isSpoken("Hörbuch"))
        assertFalse(isSpoken("Rock"))
    }

    @Test
    fun `starts again what was only begun or heard to the end`() {
        val track = chapter(1)
        assertEquals(0, kept(track, 1_500, 1).resumeMs)
        assertEquals(300_000, kept(track, 300_000, 1).resumeMs)
        assertEquals(0, kept(track, track.durationMs - 2_000, 1).resumeMs)
    }

    @Test
    fun `goes on from the last chapter listened to`() {
        val book = (1L..4L).map { chapter(it) }
        assertNull(placeToGoOn(book, emptyMap()))
        assertEquals(1, placeToGoOn(book, listOf(kept(book[2], 5_000, 10), kept(book[1], 90_000, 20)).byId()))
        // Stopped at the very end of a chapter, by the sleep timer for example.
        assertEquals(2, placeToGoOn(book, listOf(kept(book[1], book[1].durationMs, 20)).byId()))
        assertNull(placeToGoOn(book, listOf(kept(book[3], book[3].durationMs, 20)).byId()))
        assertNull(placeToGoOn(book.map { it.copy(isSpoken = false) }, listOf(kept(book[1], 90_000, 20)).byId()))
    }

    @Test
    fun `never uses the position of another track with the same number`() {
        val positions = listOf(kept(chapter(1), 90_000, 1)).byId()
        assertNull(positions.of(PlayedTrack(chapter(1, "Something else", minutes = 50))))
        assertEquals(90_000L, positions.of(PlayedTrack(chapter(1, "Title corrected since")))?.positionMs)
    }

    @Test
    fun `restores what is on this phone and was not listened to since`() {
        val here = listOf(chapter(11, "One"), chapter(12, "Two"), chapter(13, "Three"))
        val restored = listOf(kept(chapter(1, "One"), 1_000, 5), kept(chapter(2, "Two"), 2_000, 5), kept(chapter(3, "Gone"), 3_000, 5))
        assertEquals(
            listOf(kept(here[0], 1_000, 5)), positionsToRestore(restored, listOf(kept(here[1], 9_000, 6)), here),
        )
    }
}
