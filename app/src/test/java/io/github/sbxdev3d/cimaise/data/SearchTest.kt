package io.github.sbxdev3d.cimaise.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {

    private var nextId = 0L

    private fun track(title: String, band: String, album: String) =
        Track(++nextId, title, band, band, album, album.hashCode().toLong(), 200_000, 0, 2020, 0)

    private val index = SearchIndex(
        buildLibrary(
            listOf(
                track("Halo", "Beyoncé", "I Am… Sasha Fierce"),
                track("Déjà Vu", "Beyoncé", "B'Day"),
                track("Thunderstruck", "AC/DC", "The Razors Edge"),
                track("Under Thunder", "Sigur Rós", "Ágætis byrjun"),
                track("Me and Giuliani", "!!!", "Louden Up Now"),
                track("月亮代表我的心", "鄧麗君", "島國之情歌"),
            ),
        ),
    )

    private fun tracks(query: String) = index.search(query).tracks.map { it.title }
    private fun bands(query: String) = index.search(query).bands.map { it.name }
    private fun albums(query: String) = index.search(query).albums.map { it.title }

    @Test
    fun `accents and capitals are ignored both ways`() {
        assertEquals(listOf("Beyoncé"), bands("beyonce"))
        assertEquals(listOf("Beyoncé"), bands("BEYONCÉ"))
        assertEquals(listOf("Déjà Vu"), tracks("deja"))
        assertEquals(listOf("Ágætis byrjun"), albums("agaetis"))
    }

    @Test
    fun `punctuation is ignored`() {
        listOf("acdc", "ac/dc", "ac dc").forEach { assertEquals(listOf("AC/DC"), bands(it)) }
        assertEquals(listOf("B'Day"), albums("bday"))
        assertEquals(listOf("!!!"), bands("!!!"))
    }

    @Test
    fun `a band name can narrow down a title`() {
        assertEquals(listOf("Halo"), tracks("halo beyonce"))
        assertEquals(listOf("Halo"), tracks("beyonce hal"))
        assertTrue(tracks("beyonce").isEmpty())
        assertTrue(tracks("halo acdc").isEmpty())
    }

    @Test
    fun `names that start with the query come first`() {
        assertEquals(listOf("Thunderstruck", "Under Thunder"), tracks("thunder"))
        assertEquals(listOf("Under Thunder", "Thunderstruck"), tracks("under"))
    }

    @Test
    fun `other scripts are found`() {
        assertEquals(listOf("鄧麗君"), bands("麗君"))
        assertEquals(1, tracks("月亮").size)
    }

    @Test
    fun `an empty query finds nothing`() {
        assertTrue(index.search("").isEmpty)
        assertTrue(index.search("  ").isEmpty)
    }
}
