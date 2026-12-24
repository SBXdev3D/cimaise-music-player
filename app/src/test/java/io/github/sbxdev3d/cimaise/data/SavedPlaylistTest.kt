package io.github.sbxdev3d.cimaise.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SavedPlaylistTest {

    private val shuffled = SavedPlaylist(
        trackIds = listOf(10, 20, 30, 40),
        shuffledOrder = listOf(2, 0, 3, 1),
        repeatMode = 2,
        current = SavedPosition(index = 0, trackId = 10, positionMs = 61_500),
    )

    @Test
    fun `a playlist comes back as it was saved`() {
        assertEquals(shuffled, SavedPlaylist.decode(shuffled.encode(), shuffled.current.encode()))
        val plain = SavedPlaylist(listOf(10, 10), current = SavedPosition(1, 10, 5))
        assertEquals(plain, SavedPlaylist.decode(plain.encode(), plain.current.encode()))
    }

    @Test
    fun `a position from another playlist is ignored`() {
        val start = SavedPosition(index = 2)
        assertEquals(start, SavedPlaylist.decode(shuffled.encode(), "1,99,5000")?.current)
        assertEquals(start, SavedPlaylist.decode(shuffled.encode(), "broken")?.current)
        assertEquals(start, SavedPlaylist.decode(shuffled.encode(), null)?.current)
    }

    @Test
    fun `damaged or empty playlists are ignored`() {
        assertNull(SavedPlaylist.decode("", null))
        assertNull(SavedPlaylist.decode("10,20\n0,0\n0", null))
        assertNull(SavedPlaylist.decode(SavedPlaylist(emptyList()).encode(), null))
    }

    @Test
    fun `tracks that left the phone are skipped`() {
        val kept = shuffled.keeping { it != 30L }
        assertEquals(listOf(10L, 20L, 40L), kept.trackIds)
        assertEquals(listOf(0, 2, 1), kept.shuffledOrder)
        assertEquals(shuffled.current, kept.current)
    }

    @Test
    fun `the next track takes over when the current one left the phone`() {
        val kept = shuffled.keeping { it != 10L }
        assertEquals(SavedPosition(index = 2, trackId = 40), kept.current)
        val last = shuffled.copy(current = SavedPosition(1, 20, 9)).keeping { it != 20L }
        assertEquals(SavedPosition(index = 1, trackId = 30), last.current)
        assertEquals(emptyList<Long>(), shuffled.keeping { false }.trackIds)
    }
}
