package io.github.sbxdev3d.cimaise.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class M3uTest {
    private fun track(id: Long, title: String, artist: String = "Halden Row", seconds: Int = 200) = Track(
        id, title, artist, artist, "Low Tide", 10, seconds * 1000L, number = 1, year = 2020, addedAt = 0,
    )

    private val harbour = track(1, "Harbour Lights")
    private val wind = track(2, "Second Wind")
    private val summer = track(3, "Été", artist = "Émilie")
    private val live = track(4, "Harbour Lights", artist = "Mira Voss")
    private val tracks = listOf(harbour, wind, summer, live)
    private val root = "/storage/emulated/0/Music"
    private val paths = mapOf(
        1L to "$root/Halden Row/Low Tide/01 Harbour Lights.mp3",
        2L to "$root/Halden Row/Low Tide/02 Second Wind.mp3",
        3L to "$root/Émilie/01.mp3",
        4L to "$root/Mira Voss/01.mp3",
    )
    private val finder = FileFinder(tracks, paths)

    private fun find(path: String, label: String? = null) = finder.find(M3uEntry(path, label))

    @Test
    fun `reads back what it wrote`() {
        val file = decodeM3u(encodeM3u("Été\n2026", tracks, paths).encodeToByteArray())
        assertEquals("Été 2026", file.name)
        assertEquals(M3uEntry(paths.getValue(1), "Halden Row - Harbour Lights", 200), file.entries.first())
        assertEquals(tracks, file.entries.map(finder::find))
    }

    @Test
    fun `reads files of other apps`() {
        val text = "\uFEFF#extm3u\r\n\r\n# a note\r\n#EXTINF:-1 id=\"\",Mira Voss - Harbour Lights\r\na.mp3\r\n  b.mp3  \r\n"
        assertEquals(
            listOf(M3uEntry("a.mp3", "Mira Voss - Harbour Lights"), M3uEntry("b.mp3")),
            decodeM3u(text.encodeToByteArray()).entries,
        )
        assertEquals("Émilie/01.mp3", decodeM3u("Émilie/01.mp3".toByteArray(charset("windows-1252"))).entries.single().path)
    }

    @Test
    fun `finds files that come from elsewhere`() {
        assertEquals(wind, find("C:\\Users\\Me\\Music\\Halden Row\\low tide\\02 second wind.MP3"))
        assertEquals(wind, find("../Low Tide/02 Second Wind.mp3"))
        assertEquals(wind, find("02 Second Wind.mp3"))
        assertEquals(wind, find("file:///home/me/Halden%20Row/Low%20Tide/02%20Second%20Wind.mp3"))
        // An accent written in two parts, as on a Mac.
        assertEquals(summer, find("E\u0301milie/01.mp3"))
    }

    @Test
    fun `goes by the names when the file is elsewhere`() {
        assertEquals(wind, find("/sdcard/new/x.flac", "Halden Row - Second Wind"))
        assertEquals(live, find("01.mp3", "Mira Voss - Harbour Lights"))
    }

    @Test
    fun `chooses no track rather than a wrong one`() {
        assertNull(find("01.mp3"))
        assertNull(find("Someone Else/01.mp3"))
        assertNull(find("Other/02 Second Wind.mp3", "Someone Else - Another Song"))
        assertNull(find("https://radio.example/stream"))
        assertNull(find(""))
    }

    @Test
    fun `finds a file whose names were corrected since`() {
        assertEquals(wind, find(paths.getValue(2), "Unknown - Track 2"))
    }
}
