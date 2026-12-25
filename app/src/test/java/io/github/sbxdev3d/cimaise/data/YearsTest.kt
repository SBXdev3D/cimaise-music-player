package io.github.sbxdev3d.cimaise.data

import org.junit.Assert.assertEquals
import org.junit.Test

class YearsTest {
    @Test
    fun `finds the year in a date`() {
        assertEquals(1998, yearOf(listOf("TDRC" to "1998-05-01T10:00")))
        assertEquals(1998, yearOf(listOf("date" to "01/05/1998")))
        assertEquals("the recording before the first release", 2004, yearOf(listOf("TDOR" to "1971", "TDRC" to "2004")))
        assertEquals("the next one when the first says nothing", 1971, yearOf(listOf("TDRC" to "", "TDOR" to "1971")))
        assertEquals(0, yearOf(listOf("TDRC" to "98", "TIT2" to "1999")))
        assertEquals(0, yearOf(emptyList()))
    }
}
