package io.github.sbxdev3d.cimaise.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryTest {

    private fun track(id: Long, albumId: Long, number: Int, band: String = "Halden Row", added: Long = 0) = Track(
        id = id,
        title = "Track $id",
        artist = band,
        band = band,
        album = "Album $albumId",
        albumId = albumId,
        durationMs = 60_000,
        number = number,
        year = 2020,
        addedAt = added,
    )

    @Test
    fun `tracks follow disc then track number`() {
        val library = buildLibrary(listOf(track(1, 1, 2001), track(2, 1, 1002), track(3, 1, 1001)))
        assertEquals(listOf(3L, 2L, 1L), library.album(1)!!.tracks.map { it.id })
    }

    @Test
    fun `a compilation stays one album`() {
        val library = buildLibrary(
            listOf(track(1, 1, 1, "Mira Voss"), track(2, 1, 2, "Oba Lune"), track(3, 1, 3, "Oba Lune")),
        )
        assertEquals(1, library.albums.size)
        assertEquals("Oba Lune", library.albums.single().band)
    }

    @Test
    fun `albums start with the newest`() {
        val library = buildLibrary(listOf(track(1, 1, 1, added = 10), track(2, 2, 1, added = 20)))
        assertEquals(listOf(2L, 1L), library.albums.map { it.id })
    }

    @Test
    fun `an empty phone gives an empty library`() {
        val library = buildLibrary(emptyList())
        assertEquals(0, library.albums.size)
        assertNull(library.album(1))
    }
}
