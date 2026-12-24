package io.github.sbxdev3d.cimaise.data

import android.content.Context
import android.os.Build
import android.provider.MediaStore
import io.github.sbxdev3d.cimaise.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads the music on the phone from Android's own media index, which stays fast on large libraries. */
class MusicLibrary(private val context: Context) {

    suspend fun load(minDurationMs: Long): Library = withContext(Dispatchers.IO) {
        buildLibrary(queryTracks(minDurationMs))
    }

    /** Every track by id, whatever its length. Empty without access to the phone's music. */
    suspend fun tracksById(): Map<Long, Track> = withContext(Dispatchers.IO) {
        try {
            queryTracks(minDurationMs = 0).associateBy { it.id }
        } catch (_: SecurityException) {
            emptyMap()
        }
    }

    fun trackIds(): Set<Long> = try {
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Audio.Media._ID),
            "${MediaStore.Audio.Media.IS_MUSIC} != 0",
            null,
            null,
        )?.use { cursor -> buildSet { while (cursor.moveToNext()) add(cursor.getLong(0)) } }.orEmpty()
    } catch (_: SecurityException) {
        emptySet()
    }

    private fun queryTracks(minDurationMs: Long): List<Track> {
        val hasAlbumArtist = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        val columns = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.TRACK)
            add(MediaStore.Audio.Media.YEAR)
            add(MediaStore.Audio.Media.DATE_ADDED)
            if (hasAlbumArtist) add(ALBUM_ARTIST)
        }.toTypedArray()

        val unknownBand = context.getString(R.string.unknown_band)
        val unknownAlbum = context.getString(R.string.unknown_album)
        val tracks = mutableListOf<Track>()

        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            columns,
            "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= ?",
            arrayOf(minDurationMs.toString()),
            null,
        )?.use { cursor ->
            val id = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val title = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artist = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val album = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumId = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val duration = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val number = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val year = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
            val added = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val albumArtist = if (hasAlbumArtist) cursor.getColumnIndexOrThrow(ALBUM_ARTIST) else -1

            while (cursor.moveToNext()) {
                val trackArtist = cursor.getString(artist).known() ?: unknownBand
                tracks += Track(
                    id = cursor.getLong(id),
                    title = cursor.getString(title).orEmpty(),
                    artist = trackArtist,
                    band = (if (albumArtist >= 0) cursor.getString(albumArtist).known() else null) ?: trackArtist,
                    album = cursor.getString(album).known() ?: unknownAlbum,
                    albumId = cursor.getLong(albumId),
                    durationMs = cursor.getLong(duration),
                    number = cursor.getInt(number),
                    year = cursor.getInt(year),
                    addedAt = cursor.getLong(added),
                )
            }
        }
        return tracks
    }

    /** Android writes "<unknown>" when a tag is missing. */
    private fun String?.known(): String? =
        this?.takeUnless { it.isBlank() || it == MediaStore.UNKNOWN_STRING }

    private companion object {
        const val ALBUM_ARTIST = "album_artist"
    }
}
