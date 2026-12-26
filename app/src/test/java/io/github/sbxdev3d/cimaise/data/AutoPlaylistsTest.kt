package io.github.sbxdev3d.cimaise.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoPlaylistsTest {
    private val day = 86_400L

    private fun track(id: Long, album: Long = 1, added: Long = 0) =
        Track(id, "Track $id", "Halden Row", "Halden Row", "Album $album", album, 200_000, number = id.toInt(), year = 0, addedAt = added)

    private fun ids(kind: AutoPlaylist, tracks: List<Track>, vararg listens: TrackListens) =
        kind.tracks(buildLibrary(tracks), listens.toList()).map { it.id }

    @Test
    fun `most played counts listens, then time`() {
        val listens = arrayOf(TrackListens(1, 2, 900), TrackListens(2, 5, 100), TrackListens(3, 2, 950), TrackListens(99, 50, 9_000))
        assertEquals(listOf(2L, 3L, 1L), ids(AutoPlaylist.MostPlayed, (1L..4L).map { track(it) }, *listens))
    }

    @Test
    fun `recently added keeps the order of an album copied in one go`() {
        val tracks = listOf(track(1, 1, 10 * day), track(2, 1, 10 * day + 5), track(3, 2, 12 * day), track(4, 2, 12 * day + 9))
        assertEquals(listOf(3L, 4L, 1L, 2L), ids(AutoPlaylist.RecentlyAdded, tracks))
        assertEquals(100, ids(AutoPlaylist.RecentlyAdded, (1L..300L).map { track(it, it, it * day) }).size)
    }

    @Test
    fun `never played leaves out what was played`() {
        assertEquals(listOf(1L, 3L), ids(AutoPlaylist.NeverPlayed, (1L..3L).map { track(it) }, TrackListens(2, 1, 40_000)))
    }

    @Test
    fun `shows only those with something in them`() {
        val library = buildLibrary(listOf(track(1)))
        assertEquals(
            listOf(AutoPlaylist.RecentlyAdded, AutoPlaylist.NeverPlayed), autoPlaylists(library, emptyList()).map { it.kind },
        )
        assertEquals(
            listOf(AutoPlaylist.MostPlayed, AutoPlaylist.RecentlyAdded),
            autoPlaylists(library, listOf(TrackListens(1, 1, 40_000))).map { it.kind },
        )
        assertEquals(emptyList<FilledPlaylist>(), autoPlaylists(Library(), emptyList()))
    }
}
