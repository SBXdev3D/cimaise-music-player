package io.github.sbxdev3d.cimaise.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackFilesTest {
    @Test
    fun `a format is named as people know it`() {
        assertEquals("MP3", formatName("audio/mpeg", "song.mp3"))
        assertEquals("AAC", formatName("audio/mp4a-latm", "song.m4a"))
        assertEquals("Opus", formatName("audio/opus", "song.ogg"))
    }

    @Test
    fun `an unknown type is named after the file`() {
        assertEquals("WAV", formatName("audio/raw", "song.wav"))
        assertEquals("WMA", formatName(null, "a.b.wma"))
        assertEquals("", formatName(null, "song"))
    }

    @Test
    fun `a file is found from the name that the file manager gives it`() {
        assertEquals(Document.Numbered(42), documentIn("msf:42"))
        assertEquals(Document.Numbered(42), documentIn("audio:42"))
        assertEquals(Document.At("/storage/emulated/0/Music/a: b.mp3"), documentIn("primary:Music/a: b.mp3"))
        assertEquals(Document.At("/storage/1A2B-3C4D/a.mp3"), documentIn("1A2B-3C4D:a.mp3"))
        assertEquals(Document.At("/storage/emulated/0/Download/a.mp3"), documentIn("raw:/storage/emulated/0/Download/a.mp3"))
        for (name in listOf("42", "image:42", "msf:x", "")) assertEquals(name, null, documentIn(name))
    }
}
