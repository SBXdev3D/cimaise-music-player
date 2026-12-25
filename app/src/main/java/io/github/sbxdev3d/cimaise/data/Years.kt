package io.github.sbxdev3d.cimaise.data

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ForwardingTrackOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * The years that Android's index leaves out, such as those of MP3 files with ID3v2.4 tags. Each file is read
 * once, until it changes. What was found is only a copy, so it can be lost.
 */
class Years(private val context: Context) {

    private data class Known(val modifiedAt: Long, val year: Int)

    private val file = File(context.cacheDir, "years")
    /** For one search at a time. */
    private val searching = Mutex()

    @Volatile
    private var known: Map<Long, Known>? = null

    /** The same tracks, with the years found earlier. */
    fun complete(tracks: List<Track>): List<Track> {
        val known = known()
        return tracks.map { track ->
            val year = if (track.year > 0) 0 else known[track.id]?.takeIf { it.modifiedAt == track.modifiedAt }?.year ?: 0
            if (year > 0) track.copy(year = year) else track
        }
    }

    /** Reads the files that have no year and were not read yet. Tells whether a year was found. */
    suspend fun search(tracks: List<Track>): Boolean = withContext(Dispatchers.IO) {
        searching.withLock {
            val known = known()
            val unread = tracks.filter { it.year <= 0 && known[it.id]?.modifiedAt != it.modifiedAt }
            if (unread.isEmpty()) return@withLock false
            val found = HashMap<Long, Known>()
            try {
                for (track in unread) {
                    ensureActive()
                    found[track.id] = Known(track.modifiedAt, read(track.id))
                }
            } finally {
                // Also when the app is left halfway. Files that are gone are forgotten.
                val ids = tracks.mapTo(HashSet()) { it.id }
                save(known.filterKeys { it in ids } + found)
            }
            found.values.any { it.year > 0 }
        }
    }

    private fun read(id: Long): Int = try {
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
        context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
            FileInputStream(descriptor.fileDescriptor).use { yearIn(it.channel) }
        } ?: 0
    } catch (_: IOException) {
        0
    } catch (_: RuntimeException) {
        // A damaged file, or one that Android refuses to open.
        0
    }

    private fun known(): Map<Long, Known> = known ?: try {
        file.readLines().mapNotNull { line ->
            val (id, modifiedAt, year) = line.split(' ').mapNotNull { it.toLongOrNull() }.takeIf { it.size == 3 }
                ?: return@mapNotNull null
            id to Known(modifiedAt, year.toInt())
        }.toMap()
    } catch (_: IOException) {
        emptyMap()
    }.also { known = it }

    private fun save(new: Map<Long, Known>) {
        known = new
        try {
            file.writeText(new.entries.joinToString("\n") { (id, it) -> "$id ${it.modifiedAt} ${it.year}" })
        } catch (_: IOException) {
            // Read again next time.
        }
    }
}

private const val MAX_READS = 2_000

/** The year in the tags of an audio file of any kind that the player knows, or 0. */
@OptIn(UnstableApi::class)
internal fun yearIn(file: FileChannel): Int {
    val reader = DataReader { buffer, offset, length -> file.read(ByteBuffer.wrap(buffer, offset, length)) }
    fun input(position: Long): DefaultExtractorInput {
        file.position(position)
        return DefaultExtractorInput(reader, position, file.size())
    }

    var input = input(0)
    val extractor = DefaultExtractorsFactory().setDisableArtworkMetadata(true).createExtractors().firstOrNull {
        try {
            it.sniff(input)
        } catch (_: EOFException) {
            false
        } finally {
            input.resetPeekPosition()
        }
    } ?: return 0

    val tags = TagOutput()
    extractor.init(tags)
    try {
        val next = PositionHolder()
        repeat(MAX_READS) {
            when (extractor.read(input, next)) {
                Extractor.RESULT_SEEK -> input = input(next.position)
                Extractor.RESULT_END_OF_INPUT -> return tags.year
            }
            if (tags.isRead) return tags.year
        }
    } finally {
        extractor.release()
    }
    return tags.year
}

/** Waits for the tags, and lets everything else go. */
@OptIn(UnstableApi::class)
private class TagOutput : ExtractorOutput {
    var isRead = false
        private set
    var year = 0
        private set

    override fun track(id: Int, type: Int): TrackOutput = object : ForwardingTrackOutput(DiscardingTrackOutput()) {
        override fun format(format: Format) {
            isRead = true
            if (year == 0) year = yearOf(format.metadata.dates())
        }
    }

    override fun endTracks() = Unit
    override fun seekMap(seekMap: SeekMap) = Unit
}

@OptIn(UnstableApi::class)
private fun Metadata?.dates(): List<Pair<String, String>> = this?.run {
    (0 until length()).mapNotNull { index ->
        when (val entry = get(index)) {
            is TextInformationFrame -> entry.id to entry.values.firstOrNull().orEmpty()
            is VorbisComment -> entry.key to entry.value
            else -> null
        }
    }
}.orEmpty()

/** The names of the date in ID3 and in the others, the best first. */
private val DATE_TAGS = listOf("TDRC", "TYER", "TYE", "DATE", "YEAR", "TDRL", "TDOR", "ORIGINALDATE")

/** From dates such as "1998-05-01" or "1998". */
internal fun yearOf(tags: List<Pair<String, String>>): Int = DATE_TAGS.firstNotNullOfOrNull { name ->
    tags.firstNotNullOfOrNull { (tag, value) ->
        if (tag.equals(name, ignoreCase = true)) Regex("[12]\\d{3}").find(value)?.value?.toInt() else null
    }
} ?: 0
