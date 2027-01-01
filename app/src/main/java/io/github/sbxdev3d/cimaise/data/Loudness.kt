package io.github.sbxdev3d.cimaise.data

import android.content.Context
import io.github.sbxdev3d.cimaise.playback.trackUri
import java.io.File
import java.io.FileInputStream

/** Of a long recording, the start tells enough. */
private const val MAX_US = 15 * 60_000_000L

/** What was found in a file. [lufs] is null when its own tags already tell, or when it cannot be measured. */
data class Measured(override val modifiedAt: Long, val lufs: Float?, val peak: Float) : Found {
    fun toLine(id: Long) = "$id $modifiedAt ${lufs ?: "-"} $peak"

    companion object {
        fun fromLine(line: String): Pair<Long, Measured>? {
            val parts = line.split(' ').takeIf { it.size == 4 } ?: return null
            val lufs = parts[2].toFloatOrNull()
            if (lufs == null && parts[2] != "-") return null
            return (parts[0].toLongOrNull() ?: return null) to
                Measured(parts[1].toLongOrNull() ?: return null, lufs, parts[3].toFloatOrNull() ?: return null)
        }
    }
}

/** How loud the tracks without ReplayGain tags are. */
class Loudness(private val context: Context) : Measures<Measured>(context, "loudness") {

    /** How much to multiply a track by, or null when that is not known. */
    fun gain(trackId: Long): Float? = known[trackId]?.let { found -> found.lufs?.let { measuredGain(it, found.peak) } }

    override fun read(file: File): Map<Long, Measured> = file.readLines().mapNotNull(Measured::fromLine).toMap()

    override fun write(file: File, all: Map<Long, Measured>, new: Map<Long, Measured>) =
        file.writeText(all.entries.joinToString("\n") { (id, it) -> it.toLine(id) })

    override fun nothing(track: Track) = Measured(track.modifiedAt, null, 0f)

    override fun listen(track: Track, goOn: () -> Unit): Measured {
        if (hasTags(track)) return nothing(track)
        val meter = listen(context, trackUri(track.id), 0..MAX_US, goOn, ::LoudnessMeter)
        // What was not heard may be louder, so it gets no more room than it has.
        return Measured(track.modifiedAt, meter.loudness(), if (track.durationMs * 1000 > MAX_US) 1f else meter.peak)
    }

    private fun hasTags(track: Track): Boolean =
        context.contentResolver.openFileDescriptor(trackUri(track.id), "r")?.use { descriptor ->
            FileInputStream(descriptor.fileDescriptor).use { taggedGain(tagsIn(it.channel).freeTags()) != null }
        } ?: false
}
