package io.github.sbxdev3d.cimaise.data

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.playback.OpenedFiles
import io.github.sbxdev3d.cimaise.playback.trackUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException

data class TrackDetails(
    val fileName: String,
    val format: String,
    /** 0 when it is not known, as for the two after it. */
    val sampleRate: Int,
    val bitsPerSecond: Int,
    val size: Long,
    val folder: String,
)

/** The name people know a format by, from its technical type or, failing that, from the name of the file. */
fun formatName(type: String?, fileName: String): String = when (type?.lowercase()) {
    "audio/mpeg" -> "MP3"
    "audio/mp4a-latm", "audio/aac", "audio/aac-adts" -> "AAC"
    "audio/flac" -> "FLAC"
    "audio/vorbis" -> "Vorbis"
    "audio/opus" -> "Opus"
    "audio/alac" -> "ALAC"
    "audio/3gpp", "audio/amr-wb" -> "AMR"
    else -> fileName.substringAfterLast('.', "").uppercase()
}

internal sealed interface Document {
    data class Numbered(val id: Long) : Document
    data class At(val path: String) : Document
}

/** What Android's own file manager means by the name it gives to a file. */
internal fun documentIn(name: String): Document? {
    val kind = name.substringBefore(':', "")
    val rest = name.substringAfter(':')
    return when {
        rest.isEmpty() || kind.isEmpty() -> null
        kind == "audio" || kind == "msf" -> rest.toLongOrNull()?.let(Document::Numbered)
        kind == "raw" -> Document.At(rest)
        kind == "primary" -> Document.At("/storage/emulated/0/$rest")
        // A memory card.
        kind.matches(Regex("[0-9A-F]{4}-[0-9A-F]{4}")) -> Document.At("/storage/$kind/$rest")
        else -> null
    }
}

/** More than any song has. */
private const val MAX_LYRICS_SIZE = 1_000_000L

/** What can be done with the file of a single track. */
class TrackFiles(private val context: Context, private val library: MusicLibrary) {

    fun sharing(track: Track): Intent {
        val file = trackUri(track.id)
        val send = Intent(Intent.ACTION_SEND)
            .setType(context.contentResolver.getType(file) ?: "audio/*")
            .putExtra(Intent.EXTRA_STREAM, file)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, file)
        return Intent.createChooser(send, null)
    }

    /** Null when the file cannot be read. */
    suspend fun details(track: Track): TrackDetails? = withContext(Dispatchers.IO) {
        val file = trackUri(track.id)
        val (name, size) = nameAndSize(file) ?: return@withContext null
        val sound = soundFormat(file)
        val bitrate = readTags(file) { it.number(MediaMetadataRetriever.METADATA_KEY_BITRATE) }?.toInt() ?: 0
        TrackDetails(
            fileName = name,
            format = formatName(sound?.getString(MediaFormat.KEY_MIME), name),
            sampleRate = sound?.takeIf { it.containsKey(MediaFormat.KEY_SAMPLE_RATE) }
                ?.getInteger(MediaFormat.KEY_SAMPLE_RATE) ?: 0,
            bitsPerSecond = if (bitrate > 0 || track.durationMs <= 0) bitrate else (size * 8000 / track.durationMs).toInt(),
            size = size,
            folder = track.path,
        )
    }

    /** From the file itself, or from the LRC file with the same name beside it. Null when there are none. */
    suspend fun lyrics(id: Long): Lyrics? = withContext(Dispatchers.IO) {
        bestLyrics(
            sequence {
                // Below zero are the files from other apps, whose folder is not known.
                if (id > 0) yield(lyricsBeside(id))
                yieldAll(lyricsInside((if (id > 0) trackUri(id) else OpenedFiles.find(id)) ?: return@sequence))
            },
        )
    }

    /** Android lets apps that may read the music read the LRC files too, as subtitles. */
    private fun lyricsBeside(id: Long): Lyrics? = try {
        pathOf(id)?.let { File(it.substringBeforeLast('.') + ".lrc") }
            ?.takeIf { it.length() in 1..MAX_LYRICS_SIZE }
            ?.let { lyricsOf(it.readBytes().decodeText()) }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }

    @OptIn(UnstableApi::class)
    private fun lyricsInside(file: Uri): List<Lyrics> = try {
        context.contentResolver.openFileDescriptor(file, "r")?.use { descriptor ->
            FileInputStream(descriptor.fileDescriptor).use { tagsIn(it.channel) }
        }.orEmpty().mapNotNull { tag ->
            when (tag) {
                is BinaryFrame -> when (tag.id) {
                    "USLT", "ULT" -> lyricsInUslt(tag.data)
                    "SYLT", "SLT" -> lyricsInSylt(tag.data)
                    else -> null
                }
                is TextInformationFrame -> tag.values.takeIf { isLyricsTag(tag.description ?: tag.id) }
                    ?.let { lyricsOf(it.joinToString("\n")) }
                is VorbisComment -> if (isLyricsTag(tag.key)) lyricsOf(tag.value) else null
                is InternalFrame -> if (isLyricsTag(tag.description)) lyricsOf(tag.text) else null
                else -> null
            }
        }
    } catch (_: IOException) {
        emptyList()
    } catch (_: RuntimeException) {
        // A damaged file, or one that Android refuses to open.
        emptyList()
    }

    private fun pathOf(id: Long): String? {
        @Suppress("DEPRECATION") // The only place that tells the folder of the file and its name.
        val column = MediaStore.Audio.Media.DATA
        return context.contentResolver.query(trackUri(id), arrayOf(column), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }

    /** Android's own question, whose yes also deletes the file. */
    @RequiresApi(Build.VERSION_CODES.R)
    fun deletionRequest(id: Long): IntentSender =
        MediaStore.createDeleteRequest(context.contentResolver, listOf(trackUri(id))).intentSender

    /**
     * For Android 10 and earlier. Android 9 would forget the track but leave its file, and so would Android 10
     * when it has asked the question itself: it takes the right back just before using it, and hides the failure.
     */
    suspend fun delete(id: Long): Boolean = withContext(Dispatchers.IO) {
        try {
            val file = File(pathOf(id) ?: return@withContext false)
            if (!file.delete() && file.exists()) return@withContext false
            context.contentResolver.delete(trackUri(id), null, null)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    /** The number of the track that another app shows in its own way, if it can be told. */
    suspend fun idOf(file: Uri): Long? = withContext(Dispatchers.IO) {
        if (file.authority == MediaStore.AUTHORITY) return@withContext file.lastPathSegment?.toLongOrNull()
        if (!DocumentsContract.isDocumentUri(context, file)) return@withContext null
        when (val document = documentIn(DocumentsContract.getDocumentId(file))) {
            is Document.Numbered -> document.id
            is Document.At -> library.paths().entries.firstOrNull { it.value == document.path }?.key
            null -> null
        }
    }

    /** Describes a file that is not in the library, under the number [id]. Null when it holds no sound that can be read. */
    suspend fun read(file: Uri, id: Long): Track? = withContext(Dispatchers.IO) {
        readTags(file) { tags ->
            if (tags.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == null) return@readTags null
            fun text(key: Int) = tags.extractMetadata(key)?.takeUnless { it.isBlank() }
            val artist = text(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: context.getString(R.string.unknown_band)
            Track(
                id = id,
                title = text(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?: nameAndSize(file)?.first?.substringBeforeLast('.')
                    ?: file.lastPathSegment.orEmpty(),
                artist = artist,
                band = artist,
                album = text(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: context.getString(R.string.unknown_album),
                albumId = 0,
                durationMs = tags.number(MediaMetadataRetriever.METADATA_KEY_DURATION) ?: 0,
                number = 0,
                year = 0,
                addedAt = 0,
            )
        }
    }

    private fun nameAndSize(file: Uri): Pair<String, Long>? = opening {
        context.contentResolver.query(
            file,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { if (it.moveToFirst()) it.getString(0).orEmpty() to it.getLong(1) else null }
    }

    private fun MediaMetadataRetriever.number(key: Int): Long? = extractMetadata(key)?.toLongOrNull()

    private fun <T> readTags(file: Uri, read: (MediaMetadataRetriever) -> T?): T? {
        val tags = MediaMetadataRetriever()
        return try {
            tags.setDataSource(context, file)
            read(tags)
        } catch (_: RuntimeException) {
            // Its only way to say that a file is damaged, missing or not allowed.
            null
        } finally {
            tags.release()
        }
    }

    private fun soundFormat(file: Uri): MediaFormat? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, file, null)
            (0 until extractor.trackCount).map(extractor::getTrackFormat)
                .firstOrNull { it.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null
        } finally {
            extractor.release()
        }
    }
}
