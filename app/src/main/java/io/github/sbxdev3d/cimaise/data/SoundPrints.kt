package io.github.sbxdev3d.cimaise.data

import android.content.Context
import io.github.sbxdev3d.cimaise.playback.trackUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer

/** A minute in the middle tells how a track sounds: starts and ends are often different. */
private const val HEARD_MS = 60_000L

/** Every track takes the same room, so that a file cut short can still be read. */
private val RECORD = 2 * Long.SIZE_BYTES + PRINT_SIZE * Float.SIZE_BYTES

/** What a [SoundPrinter] found. [print] is null when the file cannot be heard, or is too short. */
class Printed(override val modifiedAt: Long, val print: FloatArray?) : Found

/** How each track sounds, to find those that are alike. */
class SoundPrints(private val context: Context) : Measures<Printed>(context, "prints1") {

    /** Kept from one search to the next, with what it was made from. */
    private var likeness: Pair<Map<Long, FloatArray>, Likeness>? = null

    /**
     * Those of [tracks] that sound close to [track], the closest first. Null when too few have been listened to, and
     * empty when [track] cannot be heard.
     */
    suspend fun closest(track: Track, tracks: List<Track>): List<Track>? = withContext(Dispatchers.Default) {
        val byId = tracks.associateBy { it.id }
        val prints = HashMap<Long, FloatArray>()
        for ((id, found) in known) if (id in byId) found.print?.let { prints[id] = it }
        if (prints.size < MIN_PRINTS) return@withContext null
        if (!isKnown(track)) known[track.id] = find(track) {}
        prints[track.id] = known[track.id]?.print ?: return@withContext emptyList()
        likeness(prints).closest(track.id).mapNotNull(byId::get)
    }

    @Synchronized
    private fun likeness(prints: Map<Long, FloatArray>): Likeness {
        likeness?.let { (from, kept) -> if (from == prints) return kept }
        return Likeness(prints).also { likeness = prints to it }
    }

    override fun nothing(track: Track) = Printed(track.modifiedAt, null)

    override fun listen(track: Track, goOn: () -> Unit): Printed {
        val from = ((track.durationMs - HEARD_MS) / 2).coerceAtLeast(0) * 1000
        val printer = listen(context, trackUri(track.id), from..from + HEARD_MS * 1000, goOn, ::SoundPrinter)
        return Printed(track.modifiedAt, printer.print())
    }

    override fun read(file: File): Map<Long, Printed> {
        val bytes = ByteBuffer.wrap(file.readBytes())
        return buildMap {
            // The same track can be there again, when its file has changed. The last one counts.
            while (bytes.remaining() >= RECORD) {
                val id = bytes.getLong()
                val modifiedAt = bytes.getLong()
                val print = FloatArray(PRINT_SIZE) { bytes.getFloat() }
                put(id, Printed(modifiedAt, print.takeIf { !it[0].isNaN() }))
            }
        }
    }

    /** Adds to the end: with thousands of tracks, writing everything each time would be slow. */
    override fun write(file: File, all: Map<Long, Printed>, new: Map<Long, Printed>) {
        val bytes = ByteBuffer.allocate(new.size * RECORD)
        for ((id, found) in new) {
            bytes.putLong(id).putLong(found.modifiedAt)
            for (i in 0 until PRINT_SIZE) bytes.putFloat(found.print?.get(i) ?: Float.NaN)
        }
        FileOutputStream(file, true).use {
            // What was cut short the last time goes.
            it.channel.truncate(file.length() / RECORD * RECORD)
            it.write(bytes.array())
        }
    }
}
