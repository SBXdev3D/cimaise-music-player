package io.github.sbxdev3d.cimaise.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistsTest {
    private fun known(id: Long, title: String = "Track $id", durationMs: Long = 100_000 + id) =
        PlayedTrack(id, title, "Halden Row", "Low Tide", durationMs)

    private fun track(id: Long, title: String = "Track $id", durationMs: Long = 100_000 + id) = Track(
        id, title, "Halden Row", "Halden Row", "Low Tide", 10, durationMs, number = 1, year = 2020, addedAt = 0,
    )

    // Position 2 was left free by a removed track.
    private val saved = listOf(0, 1, 3, 4).mapIndexed { i, position ->
        PlaylistTrack(id = i + 1L, playlistId = 5, position = position, track = known(i + 1L))
    }

    private fun move(moved: Long, target: Long): List<Long> {
        val changed = saved.withMoved(moved, target).associateBy { it.id }
        return saved.map { changed[it.id] ?: it }.sortedBy { it.position }.map { it.id }
    }

    @Test
    fun `moves a track to the place of another, both ways`() {
        assertEquals(listOf(2L, 3L, 1L, 4L), move(1, 3))
        assertEquals(listOf(4L, 1L, 2L, 3L), move(4, 1))
        assertEquals(listOf(1L, 2L, 3L, 4L), move(2, 2))
        assertEquals(listOf(1L, 2L, 3L, 4L), move(2, 99))
    }

    @Test
    fun `keeps the tracks that are not on the phone`() {
        val playlist = PlaylistWithTracks(NamedPlaylist(5, "Evening"), saved.reversed())
        val shown = PlaylistOnPhone.of(playlist, TrackFinder(listOf(track(4), track(1), track(9))))
        assertEquals(listOf(1L, 4L), shown.tracks.map { it.id })
        assertEquals(2, shown.missing)
    }

    @Test
    fun `finds a track again after a new number or a corrected title`() {
        val finder = TrackFinder(listOf(track(1, "Another", durationMs = 5), track(7, "Track 1"), track(2, "New title", 100_002)))
        assertEquals(7L, finder.find(known(1))?.id)
        assertEquals("New title", finder.find(known(2))?.title)
        assertNull(finder.find(known(3)))
    }

    @Test
    fun `restores only the playlists that are not there`() {
        val evening = PlaylistCopy("Evening", listOf(known(1), known(2)))
        val sameWithNewNumbers = PlaylistCopy("Evening", listOf(known(71, "Track 1"), known(72, "Track 2")))
        val changed = PlaylistCopy("Evening", listOf(known(1)))
        assertEquals(emptyList<PlaylistCopy>(), playlistsToRestore(listOf(evening), listOf(sameWithNewNumbers)))
        assertEquals(listOf(evening), playlistsToRestore(listOf(evening), listOf(changed)))
        assertEquals(listOf(evening), playlistsToRestore(listOf(evening, evening), emptyList()))
    }
}
