package io.github.sbxdev3d.cimaise.data

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** The playlist as it was left. Only track ids are kept: the rest is read from the phone's library again. */
data class SavedPlaylist(
    val trackIds: List<Long>,
    /** The places in [trackIds] in the order they are played, or empty when not shuffled. */
    val shuffledOrder: List<Int> = emptyList(),
    val repeatMode: Int = 0,
    val current: SavedPosition = SavedPosition(),
) {
    /** Without the tracks that have left the phone. If the current one has, the next one takes its place. */
    fun keeping(exists: (Long) -> Boolean): SavedPlaylist {
        val kept = trackIds.indices.filter { exists(trackIds[it]) }
        if (kept.size == trackIds.size) return this
        val newPlaces = kept.withIndex().associate { (new, old) -> old to new }
        val order = shuffledOrder.ifEmpty { trackIds.indices.toList() }
        val later = order.drop(order.indexOf(current.index).coerceAtLeast(0))
        val index = later.firstOrNull { it in newPlaces } ?: order.firstOrNull { it in newPlaces }
        return copy(
            trackIds = kept.map(trackIds::get),
            shuffledOrder = shuffledOrder.mapNotNull(newPlaces::get),
            current = when (index) {
                null -> SavedPosition()
                current.index -> current.copy(index = newPlaces.getValue(index))
                else -> SavedPosition(newPlaces.getValue(index), trackIds[index])
            },
        )
    }

    fun encode(): String =
        listOf(trackIds.joinToString(","), shuffledOrder.joinToString(","), repeatMode).joinToString("\n")

    companion object {
        /** Null when the text is damaged. A position that belongs to another playlist is ignored. */
        fun decode(playlist: String, position: String?): SavedPlaylist? {
            val lines = playlist.split("\n")
            if (lines.size != 3) return null
            val ids = lines[0].split(",").mapNotNull(String::toLongOrNull)
            val order = lines[1].split(",").mapNotNull(String::toIntOrNull)
            if (ids.isEmpty() || (order.isNotEmpty() && order.sorted() != ids.indices.toList())) return null
            val current = position?.let(SavedPosition::decode)?.takeIf { ids.getOrNull(it.index) == it.trackId }
            return SavedPlaylist(
                trackIds = ids,
                shuffledOrder = order,
                repeatMode = lines[2].toIntOrNull()?.takeIf { it in 0..2 } ?: 0,
                current = current ?: SavedPosition(order.firstOrNull() ?: 0),
            )
        }
    }
}

data class SavedPosition(val index: Int = 0, val trackId: Long = 0, val positionMs: Long = 0) {
    fun encode(): String = "$index,$trackId,$positionMs"

    companion object {
        fun decode(text: String): SavedPosition? {
            val (index, id, ms) = text.split(",").map(String::toLongOrNull).takeIf { it.size == 3 } ?: return null
            return SavedPosition(index?.toInt() ?: return null, id ?: return null, ms ?: return null)
        }
    }
}

/**
 * Keeps the playlist on the phone. The position changes all the time, so it has its own small file.
 * Neither is backed up: track ids mean nothing on another phone.
 */
class PlaylistStore(context: Context, private val scope: CoroutineScope) {
    private val playlist = AtomicFile(File(context.noBackupFilesDir, "playlist"))
    private val position = AtomicFile(File(context.noBackupFilesDir, "position"))

    /** One at a time, so that an older state never replaces a newer one. */
    private val disk = Dispatchers.IO.limitedParallelism(1)

    fun save(saved: SavedPlaylist) {
        scope.launch(disk) {
            playlist.write(saved.encode())
            position.write(saved.current.encode())
        }
    }

    fun save(current: SavedPosition) {
        scope.launch(disk) { position.write(current.encode()) }
    }

    suspend fun load(): SavedPlaylist? = withContext(disk) { read() }

    /** For callers that cannot wait. Prefer [load]. */
    fun read(): SavedPlaylist? = playlist.read()?.let { SavedPlaylist.decode(it, position.read()) }

    private fun AtomicFile.read(): String? = try {
        readFully().decodeToString()
    } catch (_: IOException) {
        null
    }

    /** A full disk must not stop the music: the last state written stays. */
    private fun AtomicFile.write(text: String) {
        val stream = try {
            startWrite()
        } catch (_: IOException) {
            return
        }
        try {
            stream.write(text.encodeToByteArray())
            finishWrite(stream)
        } catch (_: IOException) {
            failWrite(stream)
        }
    }
}
