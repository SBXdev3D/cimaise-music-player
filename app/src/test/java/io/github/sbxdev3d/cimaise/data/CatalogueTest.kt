package io.github.sbxdev3d.cimaise.data

import io.github.sbxdev3d.cimaise.data.Catalogue.Ids
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogueTest {

    private fun track(id: Long, title: String, band: String, albumId: Long, album: String, genre: String = "Pop") =
        Track(id, title, band, band, album, albumId, 180_000, id.toInt(), 2020, 0, genres = listOf(genre))

    private val halo = track(1, "Halo", "Beyoncé", 10, "Sasha Fierce")
    private val diva = track(2, "Diva", "Beyoncé", 10, "Sasha Fierce")
    private val crazy = track(3, "Crazy in Love", "Beyoncé", 11, "Dangerously in Love")
    private val thunder = track(4, "Thunderstruck", "AC/DC", 12, "The Razors Edge", "Rock")
    private val catalogue = Catalogue(
        buildLibrary(listOf(halo, diva, crazy, thunder)),
        listOf(PlaylistToHear(5, "Running", listOf(thunder, halo, thunder)), PlaylistToHear(6, "Empty", emptyList())),
    )

    private fun say(words: String) = catalogue.find(VoiceRequest(words))

    @Test
    fun `a track of an album is followed by the rest of it`() {
        assertEquals(Choice(listOf(halo, diva), 1), catalogue.choose(Ids.track(diva)))
        assertEquals(Choice(listOf(halo, diva)), catalogue.choose(Ids.album(10)))
    }

    @Test
    fun `a band whose name holds a slash can be chosen`() {
        assertEquals(Choice(listOf(thunder), shuffle = true), catalogue.choose(Ids.SHUFFLE + Ids.band("AC/DC")))
    }

    @Test
    fun `a track that is twice in a playlist starts at the right place`() {
        assertEquals(2, catalogue.choose(Ids.track(5, 2, thunder))?.start)
        assertEquals("changed since", 1, catalogue.choose(Ids.track(5, 0, halo))?.start)
    }

    @Test
    fun `a name that stands for nothing plays nothing`() {
        for (id in listOf("", "root", "album/99", "album/x", "band/Nobody", "playlist/6", "playlist/9/1", "12")) {
            assertNull(id, catalogue.choose(id))
        }
    }

    @Test
    fun `everything is shuffled`() {
        assertEquals(4, catalogue.choose(Ids.EVERYTHING)?.tracks?.size)
        assertTrue(say("")!!.shuffle)
    }

    @Test
    fun `a whole name wins`() {
        assertEquals(Choice(listOf(thunder, halo, thunder)), say("running"))
        assertEquals(Choice(listOf(halo, diva)), say("Halo"))
        assertEquals(3, say("beyonce")?.tracks?.size)
        assertEquals(Choice(listOf(thunder), shuffle = true), say("rock"))
    }

    @Test
    fun `words that are in no name are left out`() {
        assertEquals(Choice(listOf(halo, diva), 1), say("Diva by Beyoncé"))
        assertNull(say("Mozart"))
    }

    @Test
    fun `what the assistant has understood comes before the words`() {
        assertEquals(listOf(crazy), catalogue.find(VoiceRequest("x", album = "Dangerously in Love", band = "Beyoncé"))?.tracks)
        assertEquals(1, catalogue.find(VoiceRequest("x", title = "Diva", band = "Beyoncé"))?.start)
        assertEquals(listOf(thunder), catalogue.find(VoiceRequest("x", genre = "Rock"))?.tracks)
        assertNull(catalogue.find(VoiceRequest("Mozart", band = "Mozart")))
    }
}
