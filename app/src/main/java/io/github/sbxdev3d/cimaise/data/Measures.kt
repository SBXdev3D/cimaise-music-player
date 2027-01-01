package io.github.sbxdev3d.cimaise.data

import android.content.Context
import android.os.Process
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
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

private const val SAVE_EVERY = 10

data class Measuring(val done: Int = 0, val total: Int = 0, val isRunning: Boolean = false)

/** What was found in a file, as it was at [modifiedAt]. */
interface Found {
    val modifiedAt: Long
}

/** What is found by listening to the tracks. Each file is listened to once, until it changes, and is never written to. */
abstract class Measures<T : Found>(context: Context, fileName: String) {

    // The numbers of the tracks mean nothing on another phone.
    private val file = File(context.noBackupFilesDir, fileName)
    protected val known: ConcurrentHashMap<Long, T> by lazy {
        try {
            ConcurrentHashMap(read(file))
        } catch (_: IOException) {
            // Nothing yet.
            ConcurrentHashMap()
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

    protected abstract fun read(file: File): Map<Long, T>

    /** [new] are those found since the last time. */
    protected abstract fun write(file: File, all: Map<Long, T>, new: Map<Long, T>)

    /** Can throw an [IOException] or a [RuntimeException] when the file cannot be heard. */
    protected abstract fun listen(track: Track, goOn: () -> Unit): T

    /** For a damaged file, or a format that this phone does not know. */
    protected abstract fun nothing(track: Track): T

    protected fun isKnown(track: Track) = known[track.id]?.modifiedAt == track.modifiedAt

    /** Counts what is left of [tracks]. Tells whether there is something. */
    suspend fun count(tracks: List<Track>): Boolean =
        state.value.isRunning || withContext(Dispatchers.IO) { left(tracks).isNotEmpty() }

    private fun left(tracks: List<Track>): List<Track> {
        val left = tracks.filterNot(::isKnown)
        _state.update { it.copy(done = tracks.size - left.size, total = tracks.size) }
        return left
    }

    suspend fun measure(tracks: List<Track>) = measuring.withLock {
        withContext(worker) {
            running = coroutineContext.job
            _state.update { it.copy(isRunning = true) }
            val new = HashMap<Long, T>()
            try {
                // Files that are gone are remembered: they can be on a memory card that comes back.
                left(tracks).forEach { track ->
                    val found = find(track) { ensureActive() }
                    known[track.id] = found
                    new[track.id] = found
                    _state.update { it.copy(done = it.done + 1) }
                    if (new.size == SAVE_EVERY) save(new)
                }
            } finally {
                save(new)
                running = null
                _state.update { it.copy(isRunning = false) }
            }
        }
    }

    fun stop() {
        running?.cancel()
    }

    protected fun find(track: Track, goOn: () -> Unit): T = try {
        listen(track, goOn)
    } catch (_: IOException) {
        nothing(track)
    } catch (stopped: CancellationException) {
        throw stopped
    } catch (_: RuntimeException) {
        nothing(track)
    }

    private fun save(new: MutableMap<Long, T>) {
        if (new.isEmpty()) return
        try {
            write(file, known, new)
        } catch (_: IOException) {
            // Measured again next time.
        }
        new.clear()
    }
}
