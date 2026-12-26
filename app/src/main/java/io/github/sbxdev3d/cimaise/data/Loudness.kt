package io.github.sbxdev3d.cimaise.data

import android.content.Context
import android.os.Process
import io.github.sbxdev3d.cimaise.playback.trackUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** Of a long recording, the start tells enough. */
private const val MAX_US = 15 * 60_000_000L
private const val SAVE_EVERY = 10

data class Measuring(val done: Int = 0, val total: Int = 0, val isRunning: Boolean = false)

/** What was found in a file. [lufs] is null when its own tags already tell, or when it cannot be measured. */
data class Measured(val modifiedAt: Long, val lufs: Float?, val peak: Float) {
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

/**
 * How loud the tracks without ReplayGain tags are. Each file is listened to once, until it changes, and is never
 * written to.
 */
class Loudness(private val context: Context) {

    // The numbers of the tracks mean nothing on another phone.
    private val file = File(context.noBackupFilesDir, "loudness")
    private val known: ConcurrentHashMap<Long, Measured> by lazy {
        ConcurrentHashMap<Long, Measured>().apply {
            try {
                file.forEachLine { line -> Measured.fromLine(line)?.let { (id, it) -> put(id, it) } }
            } catch (_: IOException) {
                // Nothing yet.
            }
        }
    }

    /** One file at a time, after everything else that the phone has to do. */
    private val worker = Executors.newSingleThreadExecutor { work ->
        Thread {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            work.run()
        }
    }.asCoroutineDispatcher()
    private val measuring = Mutex()

    @Volatile
    private var running: Job? = null

    private val _state = MutableStateFlow(Measuring())
    val state: StateFlow<Measuring> = _state

    /** How much to multiply a track by, or null when that is not known. */
    fun gain(trackId: Long): Float? = known[trackId]?.let { found -> found.lufs?.let { measuredGain(it, found.peak) } }

    /** Counts what is left of [tracks]. Tells whether there is something. */
    suspend fun count(tracks: List<Track>): Boolean =
        state.value.isRunning || withContext(Dispatchers.IO) { left(tracks).isNotEmpty() }

    private fun left(tracks: List<Track>): List<Track> {
        val left = tracks.filter { known[it.id]?.modifiedAt != it.modifiedAt }
        _state.update { it.copy(done = tracks.size - left.size, total = tracks.size) }
        return left
    }

    suspend fun measure(tracks: List<Track>) = measuring.withLock {
        withContext(worker) {
            running = coroutineContext.job
            _state.update { it.copy(isRunning = true) }
            try {
                // Files that are gone are remembered: they can be on a memory card that comes back.
                left(tracks).forEachIndexed { index, track ->
                    known[track.id] = measure(track) { ensureActive() }
                    _state.update { it.copy(done = it.done + 1) }
                    if (index % SAVE_EVERY == SAVE_EVERY - 1) save()
                }
            } finally {
                save()
                running = null
                _state.update { it.copy(isRunning = false) }
            }
        }
    }

    fun stop() {
        running?.cancel()
    }

    private fun measure(track: Track, goOn: () -> Unit): Measured {
        val nothing = Measured(track.modifiedAt, null, 0f)
        return try {
            if (hasTags(track)) return nothing
            val meter = measure(context, trackUri(track.id), MAX_US, goOn)
            // What was not heard may be louder, so it gets no more room than it has.
            Measured(track.modifiedAt, meter.loudness(), if (track.durationMs * 1000 > MAX_US) 1f else meter.peak)
        } catch (_: IOException) {
            nothing
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (_: RuntimeException) {
            // A damaged file, or a format that this phone does not know.
            nothing
        }
    }

    private fun hasTags(track: Track): Boolean =
        context.contentResolver.openFileDescriptor(trackUri(track.id), "r")?.use { descriptor ->
            FileInputStream(descriptor.fileDescriptor).use { taggedGain(tagsIn(it.channel).freeTags()) != null }
        } ?: false

    private fun save() {
        try {
            file.writeText(known.entries.joinToString("\n") { (id, it) -> it.toLine(id) })
        } catch (_: IOException) {
            // Measured again next time.
        }
    }
}
