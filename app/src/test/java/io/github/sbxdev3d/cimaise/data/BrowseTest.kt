package io.github.sbxdev3d.cimaise.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowseTest {
    private fun track(id: Long, album: Long, genre: String? = null, year: Int = 2020, path: String = "", added: Long = 0) = Track(
        id, "Track $id", "Halden Row", "Halden Row", "Album $album", album, 60_000,
        number = (100 - id).toInt(), year = year, addedAt = added, path = path, genres = namesIn(genre),
    )

    private fun browse(vararg tracks: Track) = Browse(buildLibrary(tracks.toList()))

    @Test
    fun `reads several genres in one tag`() {
        assertEquals(listOf("Rock", "Pop"), namesIn(" Rock; Pop;;Rock"))
        assertEquals(listOf("Drum & Bass/Jungle"), namesIn("Drum & Bass/Jungle"))
        assertEquals(emptyList<String>(), namesIn(null))
    }

    @Test
    fun `genres do not mind capitals, and keep the usual spelling`() {
        val found = browse(track(1, 1, "Rock"), track(2, 1, "rock; Jazz"), track(3, 2, "Rock"), track(4, 3))
        assertEquals(listOf("Jazz", "Rock"), found.genres.map { it.name })
        assertEquals(listOf(1L, 2L), found.genre("Rock")!!.albums.map { it.id })
        assertEquals("Rock", browse(track(1, 1, "rock"), track(2, 1, "Rock")).genres.single().name)
        assertEquals(listOf(2L), found.genre("Jazz")!!.tracks.map { it.id })
    }

    @Test
    fun `finds the tracks of a composer inside albums of several`() {
        fun by(id: Long, album: Long, composers: String?) = track(id, album).copy(composers = namesIn(composers))
        val found = browse(by(1, 1, "Clara Wieck"), by(2, 1, "Erik Satie"), by(3, 2, "ERIK SATIE; Clara Wieck"), by(4, 3, null), by(5, 3, "Erik Satie"))
        assertEquals(listOf("Clara Wieck", "Erik Satie"), found.composers.map { it.name })
        assertEquals(setOf(2L, 3L, 5L), found.composer("Erik Satie")!!.tracks.map { it.id }.toSet())
        assertEquals(setOf(1L, 2L), found.composer("Clara Wieck")!!.albums.map { it.id }.toSet())
    }

    @Test
    fun `years start with the latest and leave out the unknown`() {
        val found = browse(track(1, 1, year = 1998), track(2, 2, year = 0), track(3, 3, year = 2021), track(4, 4, year = 1998))
        assertEquals(listOf("2021", "1998"), found.years.map { it.name })
        assertEquals(listOf(1L, 4L), found.year("1998")!!.albums.map { it.id })
    }

    @Test
    fun `goes through the folders`() {
        val found = browse(
            track(1, 1, path = "Music/Halden Row/One"),
            track(2, 1, path = "Music/Halden Row/One"),
            track(3, 2, path = "Music"),
            track(4, 3, path = "Musicals"),
            track(5, 4),
        )
        val root = found.folder("")
        assertEquals(listOf(Folder("Music", 3), Folder("Musicals", 1)), root.folders)
        assertEquals(listOf(5L), root.tracks.map { it.id })
        val music = found.folder("Music")
        assertEquals(listOf(Folder("Halden Row", 2)), music.folders)
        assertEquals(listOf(3L), music.tracks.map { it.id })
        // An album follows its numbers, which go backwards here.
        assertEquals(listOf(3L, 2L, 1L), music.allTracks.map { it.id })
        val album = found.folder("Music/Halden Row/One")
        assertEquals("One", album.name)
        assertEquals(listOf(2L, 1L), album.tracks.map { it.id })
        assertTrue(found.folder("Gone").allTracks.isEmpty())
    }

    @Test
    fun `rediscovers what was loved, then what was never played`() {
        val day = 86_400_000L
        val now = 1_000 * day
        val albums = buildLibrary((1L..40L).map { track(it, it, added = (if (it == 40L) now else 100 * day) / 1000) }).albums
        val listens = listOf(
            AlbumListens(1, now - 200 * day, 9_000_000),
            AlbumListens(2, now - 100 * day, 60_000),
            AlbumListens(3, now - 10 * day, 99_000_000),
        )
        val found = rediscover(albums, listens, now, day = 1).map { it.id }
        assertEquals(8, found.size)
        assertEquals(setOf(1L, 2L), found.take(2).toSet())
        assertTrue(3L !in found && 40L !in found)
        assertEquals(found, rediscover(albums.shuffled(), listens, now, day = 1).map { it.id })
        assertNotEquals(found, rediscover(albums, listens, now, day = 2).map { it.id })
    }

    @Test
    fun `sorts the albums of a band`() {
        val albums = buildLibrary(listOf(track(1, 2, year = 1998), track(2, 1, year = 2021), track(3, 3, year = 2005))).albums
        assertEquals(listOf(1L, 3L, 2L), albums.sortedBy(BandSort.Year).map { it.id })
        assertEquals(listOf(1L, 2L, 3L), albums.sortedBy(BandSort.Title).map { it.id })
    }
}
