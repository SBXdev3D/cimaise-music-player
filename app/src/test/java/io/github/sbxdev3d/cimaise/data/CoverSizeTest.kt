package io.github.sbxdev3d.cimaise.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CoverSizeTest {
    @Test
    fun `a list, then three, two or one in a row on a phone`() {
        assertEquals(listOf(1, 3, 2, 1), CoverSize.entries.map { it.columns(medium = 2) })
    }

    @Test
    fun `more in a row on a phone held sideways`() {
        assertEquals(listOf(2, 7, 5, 2), CoverSize.entries.map { it.columns(medium = 5) })
    }

    @Test
    fun `the button goes round, a pinch stops at the ends`() {
        assertEquals(CoverSize.List, CoverSize.Large.next())
        assertEquals(CoverSize.Large, CoverSize.Large.step(bigger = true))
        assertEquals(CoverSize.List, CoverSize.Small.step(bigger = false))
        assertEquals(CoverSize.List, CoverSize.List.step(bigger = false))
        assertEquals(CoverSize.Large, CoverSize.Medium.step(bigger = true))
    }
}
