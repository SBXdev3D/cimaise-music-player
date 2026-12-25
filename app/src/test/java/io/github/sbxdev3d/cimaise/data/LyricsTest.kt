package io.github.sbxdev3d.cimaise.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTest {

    private fun timed(vararg lines: Pair<Long, String>) = Lyrics(lines.map { (at, text) -> LyricLine(text, at) })
    private fun plain(vararg lines: String) = Lyrics(lines.map { LyricLine(it) })

    @Test
    fun `reads an LRC file`() {
        val text = "\uFEFF[ar:Halden Row]\r\n[length: 03:52]\r\n\r\n[00:12.00]Lights on the water\r\n[00:15.5] And the tide\r\n[01:02:345]Comes in\r\n[03:00]\r\n"
        assertEquals(
            timed(12_000L to "Lights on the water", 15_500L to "And the tide", 62_345L to "Comes in", 180_000L to ""),
            lyricsOf(text),
        )
    }

    @Test
    fun `repeats a line that has several timings, and sorts them`() {
        assertEquals(
            timed(1_000L to "Chorus", 2_000L to "Verse", 3_000L to "Chorus"),
            lyricsOf("[00:01.00][00:03.00]Chorus\n[00:02.00]Verse"),
        )
    }

    @Test
    fun `leaves out the timings of the words and the notes`() {
        assertEquals(timed(1_000L to "One two"), lyricsOf("Written by hand\n[00:01.00]<00:01.00>One <00:01.50>two"))
    }

    @Test
    fun `a positive offset shows the lyrics sooner`() {
        assertEquals(timed(500L to "a"), lyricsOf("[offset:+500]\n[00:01.00]a"))
        assertEquals(timed(1_500L to "a"), lyricsOf("[00:01.00]a\n[offset:-500]"))
        assertEquals(timed(0L to "a"), lyricsOf("[offset:5000]\n[00:01.00]a"))
    }

    @Test
    fun `keeps lyrics without timings as they are written`() {
        assertEquals(plain("One", "", "[Chorus]", "Two"), lyricsOf("\n\nOne\n\n[Chorus]\nTwo\n\n"))
        assertFalse(lyricsOf("One")!!.isTimed)
        assertNull(lyricsOf(" \n\n"))
        assertNull(lyricsOf("[ar:Halden Row]\n[00:01.00]"))
    }

    @Test
    fun `finds the line being sung`() {
        val lyrics = timed(1_000L to "a", 2_000L to "b", 2_000L to "its translation", 3_000L to "")
        assertTrue(lyrics.linesAt(999).isEmpty())
        assertEquals(0..0, lyrics.linesAt(1_000))
        assertEquals(1..2, lyrics.linesAt(2_999))
        assertEquals(3..3, lyrics.linesAt(60_000))
        assertTrue(plain("a").linesAt(5_000).isEmpty())
    }

    @Test
    fun `prefers the lyrics that follow the music`() {
        val timed = timed(0L to "a")
        assertEquals(timed, bestLyrics(sequenceOf(null, plain("b"), timed)))
        assertEquals(plain("b"), bestLyrics(sequenceOf(plain("b"), plain("c"))))
        assertNull(bestLyrics(sequenceOf(null)))
    }

    @Test
    fun `reads the lyrics of ID3`() {
        val latin = byteArrayOf(0) + "eng".toByteArray() + "note\u0000Été\nTwo".toByteArray(charset("windows-1252"))
        assertEquals(plain("Été", "Two"), lyricsInUslt(latin))
        val wide = byteArrayOf(1) + "eng".toByteArray() + "\uFEFF".toByteArray(Charsets.UTF_16BE) + byteArrayOf(0, 0) +
            "\uFEFF[00:01.00]夜".toByteArray(Charsets.UTF_16LE)
        assertEquals(timed(1_000L to "夜"), lyricsInUslt(wide))
        assertNull(lyricsInUslt(byteArrayOf(0)))
        assertEquals("without the end of the description", plain("Two"), lyricsInUslt(byteArrayOf(3) + "engTwo".toByteArray()))
    }

    private fun sylt(vararg parts: Pair<String, Int>, unit: Byte = 2) = parts.fold(
        byteArrayOf(3) + "eng".toByteArray() + byteArrayOf(unit, 1, 0),
    ) { bytes, (text, at) -> bytes + text.toByteArray() + 0 + byteArrayOf(0, 0, (at shr 8).toByte(), at.toByte()) }

    @Test
    fun `reads the timed lyrics of ID3`() {
        assertEquals(timed(1_000L to "One", 2_000L to "Two"), lyricsInSylt(sylt("One" to 1_000, "Two" to 2_000)))
        assertEquals(
            timed(1_000L to "One two", 2_000L to "Three"),
            lyricsInSylt(sylt("One " to 1_000, "two" to 1_500, "\nTh" to 2_000, "ree" to 2_200)),
        )
        assertNull(lyricsInSylt(sylt("One" to 1_000, unit = 1)))
        assertNull(lyricsInSylt(byteArrayOf(3, 0)))
    }

    @Test
    fun `reads text in the usual codes`() {
        assertEquals("Été", "Été".toByteArray().decodeText())
        assertEquals("Été", "Été".toByteArray(charset("windows-1252")).decodeText())
        assertEquals("Été", ("\uFEFF" + "Été").toByteArray(Charsets.UTF_16LE).decodeText())
        assertEquals("Été", ("\uFEFF" + "Été").toByteArray(Charsets.UTF_16BE).decodeText())
    }
}
