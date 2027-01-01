package io.github.sbxdev3d.cimaise.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BackupTest {
    private fun track(id: Long, title: String, album: Long = 10, durationMs: Long = 200_000L + title.length) = Track(
        id, title, "Halden Row", "Halden Row", "Low Tide", album, durationMs, number = 1, year = 2020, addedAt = 0,
    )

    private fun play(track: Long, album: Long = 10, startedAt: Long = track) =
        Play(trackId = track, albumId = album, band = "Halden Row", startedAt = startedAt, listenedMs = 60_000)

    private val harbour = track(1, "Harbour \"Lights\"\n né")
    private val wind = track(2, "Second Wind")
    private val backup = Backup(
        SettingsCopy(
            ThemeChoice.Dark, CoverSize.Small, 60, setOf("Ringtones", ""), SoundSettings(true, 4, listOf(3, 0, -12, 12, 1)),
            VolumeSettings(8, inBackground = true), ExhibitionSettings(wall = false, clock = false), keepMood = true,
        ),
        plays = listOf(play(1), play(2), play(3)),
        tracks = listOf(PlayedTrack(harbour), PlayedTrack(wind)),
        playlists = listOf(PlaylistCopy("Evening", listOf(PlayedTrack(wind), PlayedTrack(harbour))), PlaylistCopy("Empty", emptyList()), PlaylistCopy("", listOf(PlayedTrack(wind)), isFavourites = true)),
        positions = listOf(KeptPosition(PlayedTrack(wind), 65_000, 900)),
    )

    @Test
    fun `reads back what it wrote`() {
        assertEquals(backup, Backup.decode(backup.encode()))
        val empty = Backup(SettingsCopy(), emptyList(), emptyList())
        assertEquals(empty, Backup.decode(empty.encode()))
    }

    @Test
    fun `refuses other files, damaged ones and later versions`() {
        val text = backup.encode()
        assertNull(Backup.decode(""))
        assertNull(Backup.decode("{}"))
        assertNull(Backup.decode("[1, 2]"))
        assertNull(Backup.decode(text.dropLast(20)))
        assertNull(Backup.decode(text.replace("\"cimaise\"", "\"other\"")))
        assertNull(Backup.decode(text.replace("\"version\":4", "\"version\":5")))
    }

    @Test
    fun `reads the backups of version 0_9_0, without playlists`() {
        val old = """{"app":"cimaise","version":1,"settings":{"theme":"Dark","coverSize":"Small","minSeconds":30,
            "excludedFolders":[]},"tracks":[{"id":1,"title":"A","artist":"B","album":"C","durationMs":9}],
            "plays":[{"track":1,"album":10,"band":"Halden Row","startedAt":1,"listenedMs":60000}]}"""
        assertEquals(
            Backup(SettingsCopy(ThemeChoice.Dark, CoverSize.Small), listOf(play(1)), listOf(PlayedTrack(1, "A", "B", "C", 9))),
            Backup.decode(old),
        )
    }

    @Test
    fun `reads the backups of version 0_10_0, without favourites`() {
        val old = backup.encode().replace("\"version\":4", "\"version\":2").replace(Regex(",?\"favourites\":(true|false)"), "")
            .replace("{,", "{")
        assertEquals(backup.playlists.map { it.copy(isFavourites = false) }, Backup.decode(old)!!.playlists)
    }

    @Test
    fun `leaves out impossible listens and unknown settings`() {
        val odd = backup.copy(plays = listOf(play(1), play(2, startedAt = 0), play(3).copy(listenedMs = -5)))
        val read = Backup.decode(odd.encode().replace("\"Dark\"", "\"Purple\""))
        assertNotNull(read)
        assertEquals(listOf(play(1)), read!!.plays)
        assertEquals(ThemeChoice.System, read.settings.theme)
    }

    @Test
    fun `changes nothing on the same phone, even for a track deleted since`() {
        assertEquals(backup.plays, backup.playsFor(listOf(harbour, wind)))
        assertEquals(backup.plays, backup.playsFor(listOf(harbour)))
    }

    @Test
    fun `finds the tracks by name on another phone`() {
        // Number 2 is another track here, and number 3 was already unknown when the backup was made.
        val library = listOf(track(2, "Harbour \"Lights\"\n né", album = 70), track(8, "Second Wind", album = 70))
        assertEquals(
            listOf(2L to 70L, 8L to 70L, 0L to 0L),
            backup.playsFor(library).map { it.trackId to it.albumId },
        )
    }

    @Test
    fun `counts no other track when the music is not there`() {
        val library = listOf(track(1, "Something else"), track(3, "Another"))
        assertEquals(listOf(0L, 0L, 0L), backup.playsFor(library).map { it.trackId })
    }

    @Test
    fun `picks the closest length among tracks of the same name`() {
        val library = listOf(track(5, "Second Wind", durationMs = 90_000), track(6, "Second Wind", durationMs = 201_000))
        assertEquals(6L, backup.playsFor(library)[1].trackId)
    }

    @Test
    fun `restoring twice adds nothing, and finds music copied in between`() {
        val first = changesToRestore(backup.playsFor(emptyList()), present = emptyList())
        assertEquals(listOf(0L, 0L, 0L), first.map { it.trackId })
        val present = first.mapIndexed { i, play -> play.copy(id = i + 1L) } + play(9).copy(id = 4)
        assertEquals(emptyList<Play>(), changesToRestore(backup.playsFor(emptyList()), present))
        assertEquals(
            listOf(play(71, startedAt = 1).copy(id = 1), play(72, startedAt = 2).copy(id = 2)),
            changesToRestore(backup.playsFor(listOf(harbour.copy(id = 71), wind.copy(id = 72))), present),
        )
    }
}
