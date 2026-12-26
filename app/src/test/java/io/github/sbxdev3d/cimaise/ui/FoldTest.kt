package io.github.sbxdev3d.cimaise.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FoldTest {

    @Test
    fun `open foldable phones have two pages`() {
        assertTrue(isBook(852f, 883f))
        assertTrue(isBook(841f, 701f))
        assertTrue(isBook(690f, 829f))
    }

    @Test
    fun `other phones have one, also on their side`() {
        assertFalse(isBook(412f, 915f))
        assertFalse(isBook(915f, 412f))
        // With everything on the screen made small.
        assertFalse(isBook(1110f, 500f))
    }

    @Test
    fun `without a fold the window is halved`() = assertEquals(Halves(500, 0), Halves.of(1000, null, null))

    @Test
    fun `nothing is put under the hinge`() = assertEquals(Halves(480, 30), Halves.of(1000, 480, 510))

    @Test
    fun `the first page is on the right in languages written from there`() =
        assertEquals(Halves(490, 30), Halves.of(1000, 480, 510, mirrored = true))

    @Test
    fun `a fold near an edge is ignored`() {
        assertEquals(Halves(500, 0), Halves.of(1000, 100, 100))
        assertEquals(Halves(500, 0), Halves.of(1000, 900, 900))
    }
}
