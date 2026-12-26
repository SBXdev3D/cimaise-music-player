package io.github.sbxdev3d.cimaise.data

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CharacterCodingException

/** [atMs] is when the line is sung, or null in lyrics without timings. */
data class LyricLine(val text: String, val atMs: Long? = null)

/** Either every line has its timing, and they are in order, or none has. */
data class Lyrics(val lines: List<LyricLine>) {
    val isTimed: Boolean get() = lines.firstOrNull()?.atMs != null

    /**
     * The lines to show at [positionMs]: several when they are sung at the same time, such as a line and its
     * translation. Empty before the first one, and when there are no timings.
     */
    fun linesAt(positionMs: Long): IntRange {
        val last = lines.indexOfLast { it.atMs != null && it.atMs <= positionMs }
        if (last < 0) return IntRange.EMPTY
        return lines.indexOfFirst { it.atMs == lines[last].atMs }..last
    }
}

/** [01:23.45], where some files put a colon before the last part or leave it out. */
private val TIMING = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")

/** The timing of a single word, inside a line. */
private val WORD_TIMING = Regex("""<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>""")

/** [ar:Halden Row] */
private val TAG = Regex("""\[([a-zA-Z#]+):(.*)]""")

/** Reads the text of an LRC file, or lyrics without timings. Null when nothing is left to show. */
fun lyricsOf(text: String): Lyrics? {
    val timed = mutableListOf<LyricLine>()
    val plain = mutableListOf<LyricLine>()
    var offset = 0L
    text.removePrefix("\uFEFF").lineSequence().map { it.trim() }.forEach { line ->
        TAG.matchEntire(line)?.let { tag ->
            val (name, value) = tag.destructured
            if (name.equals("offset", ignoreCase = true)) offset = value.trim().removePrefix("+").toLongOrNull() ?: 0
            return@forEach
        }
        var rest = line
        val timings = mutableListOf<Long>()
        while (true) {
            val timing = TIMING.matchAt(rest, 0) ?: break
            val (minutes, seconds, fraction) = timing.destructured
            timings += minutes.toLong() * 60_000 + seconds.toLong() * 1000 + fraction.padEnd(3, '0').toLong()
            rest = rest.substring(timing.value.length).trimStart()
        }
        rest = rest.replace(WORD_TIMING, "").trim()
        timings.mapTo(timed) { LyricLine(rest, it) }
        if (timings.isEmpty()) plain += LyricLine(rest)
    }
    if (timed.any { it.text.isNotEmpty() }) {
        // A line without a timing among the others is a note of the person who wrote the file.
        return Lyrics(timed.map { it.copy(atMs = (it.atMs!! - offset).coerceAtLeast(0)) }.sortedBy { it.atMs })
    }
    return Lyrics(plain.dropWhile { it.text.isEmpty() }.dropLastWhile { it.text.isEmpty() }).takeIf { it.lines.isNotEmpty() }
}

/** The one that follows the music, or else the first. */
fun bestLyrics(found: Sequence<Lyrics?>): Lyrics? {
    var first: Lyrics? = null
    found.filterNotNull().forEach {
        if (it.isTimed) return it
        if (first == null) first = it
    }
    return first
}

/** The names that the lyrics have in the tags other than ID3's own. */
private val LYRICS_TAGS = listOf("SYNCEDLYRICS", "LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS", "USLT")

internal fun isLyricsTag(name: String) = LYRICS_TAGS.any { it.equals(name, ignoreCase = true) }

/** The "USLT" frame of ID3: the code of the text, the language, a description, then the lyrics. */
internal fun lyricsInUslt(frame: ByteArray): Lyrics? {
    val text = Id3Text(frame, start = 4) ?: return null
    text.next()
    return text.rest()?.let(::lyricsOf)
}

/** The "SYLT" frame of ID3, which has a time after each part of the text. */
internal fun lyricsInSylt(frame: ByteArray): Lyrics? {
    val text = Id3Text(frame, start = 6) ?: return null
    // Timings can also be counted in frames of the sound, and the text can be the chords.
    if (frame[4] != 2.toByte() || frame[5] !in 0..2) return null
    text.next()
    val parts = mutableListOf<LyricLine>()
    while (true) {
        val part = text.next() ?: break
        parts += LyricLine(part, text.number() ?: break)
    }
    // Some files time each syllable, and only begin a line with a line break.
    val bySyllable = parts.drop(1).any { it.text.startsWith('\n') || it.text.startsWith('\r') }
    val lines = mutableListOf<LyricLine>()
    parts.forEach { part ->
        if (bySyllable && lines.isNotEmpty() && part.text.firstOrNull() !in listOf('\n', '\r')) {
            lines += lines.removeAt(lines.lastIndex).let { it.copy(text = it.text + part.text) }
        } else {
            lines += part
        }
    }
    return Lyrics(lines.map { it.copy(text = it.text.trim()) }.sortedBy { it.atMs })
        .takeIf { lyrics -> lyrics.lines.any { it.text.isNotEmpty() } }
}

/** Reads the texts of a frame one after the other. */
private class Id3Text private constructor(private val bytes: ByteArray, private var at: Int, private val code: Charset) {
    private val width = if (code == Charsets.UTF_16 || code == Charsets.UTF_16BE) 2 else 1

    /** Up to the zero that ends it, or null when there is none. */
    fun next(): String? {
        var end = at
        while (end + width <= bytes.size) {
            if ((0 until width).all { bytes[end + it] == 0.toByte() }) {
                return String(bytes, at, end - at, code).also { at = end + width }
            }
            end += width
        }
        return null
    }

    fun number(): Long? {
        if (at + 4 > bytes.size) return null
        return (ByteBuffer.wrap(bytes, at, 4).int.toLong() and 0xFFFFFFFF).also { at += 4 }
    }

    fun rest(): String? = if (at < bytes.size) String(bytes, at, bytes.size - at, code).trimEnd('\u0000') else null

    companion object {
        operator fun invoke(bytes: ByteArray, start: Int): Id3Text? {
            if (bytes.size <= start) return null
            val code = when (bytes[0].toInt()) {
                0 -> charset("windows-1252")
                1 -> Charsets.UTF_16
                2 -> Charsets.UTF_16BE
                3 -> Charsets.UTF_8
                else -> return null
            }
            return Id3Text(bytes, start, code)
        }
    }
}

/** Text files are in UTF-8, in UTF-16 when their first bytes say so, or in the code of Windows when they are old. */
internal fun ByteArray.decodeText(): String = when {
    size >= 2 && this[0].toInt() + this[1].toInt() == -3 && this[0] in -2..-1 -> toString(Charsets.UTF_16)
    else -> try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(this)).toString()
    } catch (_: CharacterCodingException) {
        toString(charset("windows-1252"))
    }
}
