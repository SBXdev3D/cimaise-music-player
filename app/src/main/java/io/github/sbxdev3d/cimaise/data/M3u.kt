package io.github.sbxdev3d.cimaise.data

import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.text.Normalizer
import kotlin.math.abs

/** One line of an M3U file. [label] is usually "artist - title", and often missing. */
data class M3uEntry(val path: String, val label: String? = null, val seconds: Int = 0)

data class M3u(val name: String?, val entries: List<M3uEntry>)

/** [paths] are full addresses, so that the file works from any folder of the phone. */
fun encodeM3u(name: String, tracks: List<Track>, paths: Map<Long, String>): String = buildString {
    append("#EXTM3U\n#PLAYLIST:").append(name.oneLine()).append('\n')
    tracks.forEach { track ->
        val path = paths[track.id] ?: return@forEach
        append("#EXTINF:").append((track.durationMs + 500) / 1000).append(',')
        append(track.artist.oneLine()).append(" - ").append(track.title.oneLine()).append('\n')
        append(path).append('\n')
    }
}

private fun String.oneLine() = replace(Regex("[\\r\\n]+"), " ")

fun decodeM3u(bytes: ByteArray): M3u {
    var name: String? = null
    var label: String? = null
    var seconds = 0
    val entries = mutableListOf<M3uEntry>()
    bytes.decodeText().removePrefix("\uFEFF").lineSequence().map { it.trim() }.forEach { line ->
        when {
            line.isEmpty() -> Unit
            line.startsWith("#PLAYLIST:", ignoreCase = true) -> name = line.substringAfter(':').trim().ifEmpty { null }
            line.startsWith("#EXTINF:", ignoreCase = true) -> {
                val info = line.substringAfter(':')
                // Some apps add notes after the length: 123 tvg-id="",Artist - Title
                seconds = info.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
                label = info.substringAfter(',', "").trim().ifEmpty { null }
            }
            line.startsWith("#") -> Unit
            else -> {
                entries += M3uEntry(line, label, seconds)
                label = null
                seconds = 0
            }
        }
    }
    return M3u(name, entries)
}

/** Older files are not in UTF-8 but in the code of Windows. */
private fun ByteArray.decodeText(): String = try {
    Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(this)).toString()
} catch (_: CharacterCodingException) {
    toString(charset("windows-1252"))
}

/**
 * Finds the tracks of an M3U file on the phone. The file can come from a computer, where the folders above the
 * music are others, so addresses are compared from their end.
 */
class FileFinder(tracks: Collection<Track>, paths: Map<Long, String>) {
    private class File(val track: Track, val parts: List<String>)

    private val byName = tracks.mapNotNull { track -> paths[track.id]?.let { File(track, partsOf(it)) } }
        .filter { it.parts.isNotEmpty() }
        .groupBy { it.parts.last() }
    private val byLabel = tracks.groupBy { "${it.artist} - ${it.title}".comparable() }

    /** Null rather than a track that may be another one. */
    fun find(entry: M3uEntry): Track? {
        val parts = partsOf(entry.path)
        val files = parts.lastOrNull()?.let(byName::get).orEmpty()
        val alike = files.maxOfOrNull { it.sharedWith(parts) } ?: 0
        val closest = files.filter { it.sharedWith(parts) == alike }.map { it.track }
        val label = entry.label?.comparable()

        closest.filter { label == null || it.title.comparable() in label }.singleOrNull()?.let {
            if (label != null || alike >= 2 || alike == parts.size) return it
        }
        byLabel[label]?.let { named -> return named.minBy { abs(it.durationMs / 1000 - entry.seconds) } }
        // The names were corrected since, but the file is at the same place.
        return closest.singleOrNull().takeIf { alike >= 3 }
    }

    private fun File.sharedWith(other: List<String>): Int =
        parts.asReversed().zip(other.asReversed()).takeWhile { (a, b) -> a == b }.size

    private fun partsOf(path: String): List<String> {
        val plain = if (path.startsWith("file:", ignoreCase = true)) {
            try {
                URLDecoder.decode(path.drop("file:".length).replace("+", "%2B"), "UTF-8")
            } catch (_: IllegalArgumentException) {
                path.drop("file:".length)
            }
        } else {
            path
        }
        return plain.comparable().split('/', '\\').filter { it.isNotEmpty() && it != "." && it != ".." }
    }

    /** Computers do not agree on capitals, nor on how to write an accent. */
    private fun String.comparable() = Normalizer.normalize(this, Normalizer.Form.NFC).lowercase()
}
