package io.github.sbxdev3d.cimaise.data

import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.provider.MediaStore
import io.github.sbxdev3d.cimaise.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

/** What was read from the phone. */
class Music(
    val library: Library,
    /** Every folder with music in it, those left out of [library] too. */
    val folders: List<Folder>,
    /** Every track, also those that the settings leave out of [library]. */
    val tracks: List<Track>,
)

/** Reads the music on the phone from Android's own media index, which stays fast on large libraries. */
class MusicLibrary(private val context: Context) {

    private val years = Years(context)

    suspend fun load(minDurationMs: Long, excludedFolders: Set<String>): Music =
        withContext(Dispatchers.IO) {
            val tracks = years.complete(queryTracks(if (hasGenre) emptyMap() else queryGenres()))
            val longEnough = tracks.filter { it.durationMs >= minDurationMs }
            val library = buildLibrary(
                longEnough.filter { it.folder !in excludedFolders },
                various = context.getString(R.string.various_artists),
            )
            Music(library, foldersOf(longEnough), tracks)
        }

    /** Looks in the files for the years that Android does not give. Tells whether [load] would now find more. */
    suspend fun findYears(tracks: List<Track>): Boolean = years.search(tracks)

    /** Tells when music is added to the phone, changed or removed. */
    fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        context.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }.conflate()

    /** Every track by id, whatever its length. Empty without access to the phone's music. */
    suspend fun tracksById(): Map<Long, Track> = withContext(Dispatchers.IO) {
        try {
            queryTracks(if (hasGenre) emptyMap() else queryGenres()).associateBy { it.id }
        } catch (_: SecurityException) {
            emptyMap()
        }
    }

    /** The full address of the file of each track. */
    suspend fun paths(): Map<Long, String> = withContext(Dispatchers.IO) {
        @Suppress("DEPRECATION") // Only to compare and write addresses, never to open the files.
        val path = MediaStore.Audio.Media.DATA
        try {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Media._ID, path),
                isListenedTo,
                null,
                null,
            )?.use { cursor ->
                buildMap { while (cursor.moveToNext()) cursor.getString(1)?.let { put(cursor.getLong(0), it) } }
            }.orEmpty()
        } catch (_: SecurityException) {
            emptyMap()
        }
    }

    fun trackIds(): Set<Long> = try {
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Audio.Media._ID),
            isListenedTo,
            null,
            null,
        )?.use { cursor -> buildSet { while (cursor.moveToNext()) add(cursor.getLong(0)) } }.orEmpty()
    } catch (_: SecurityException) {
        emptySet()
    }

    /** The genres of each track, for Android 10 and earlier, which keep them apart. */
    private fun queryGenres(): Map<Long, List<String>> {
        val names = context.contentResolver.query(
            MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME),
            null,
            null,
            null,
        )?.use { cursor -> buildMap { while (cursor.moveToNext()) put(cursor.getLong(0), namesIn(cursor.getString(1))) } }
        val found = HashMap<Long, List<String>>()
        names.orEmpty().forEach { (id, genres) ->
            context.contentResolver.query(
                MediaStore.Audio.Genres.Members.getContentUri("external", id),
                arrayOf(MediaStore.Audio.Genres.Members.AUDIO_ID),
                null,
                null,
                null,
            )?.use { cursor -> while (cursor.moveToNext()) found.merge(cursor.getLong(0), genres) { a, b -> a + b } }
        }
        return found
    }

    /** [genres] is for the versions of Android that do not give them with the track. */
    private fun queryTracks(genres: Map<Long, List<String>>): List<Track> {
        val hasAlbumArtist = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        @Suppress("DEPRECATION") // The only place Android 9 and earlier tell.
        val pathColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.RELATIVE_PATH
        } else {
            MediaStore.Audio.Media.DATA
        }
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
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            add(MediaStore.Audio.Media.COMPOSER)
            addAll(spokenColumns)
            add(pathColumn)
            if (hasAlbumArtist) add(ALBUM_ARTIST)
            if (hasGenre) add(GENRE)
        }.toTypedArray()

        val unknownBand = context.getString(R.string.unknown_band)
        val unknownAlbum = context.getString(R.string.unknown_album)
        val tracks = mutableListOf<Track>()

        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            columns,
            "($isListenedTo) AND ${MediaStore.Audio.Media.DURATION} >= 0",
            null,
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
            val modified = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
            val path = cursor.getColumnIndexOrThrow(pathColumn)
            val composer = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.COMPOSER)
            val spoken = spokenColumns.map(cursor::getColumnIndexOrThrow)
            val albumArtist = if (hasAlbumArtist) cursor.getColumnIndexOrThrow(ALBUM_ARTIST) else -1
            val genre = if (hasGenre) cursor.getColumnIndexOrThrow(GENRE) else -1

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
                    path = folderPath(cursor.getString(path).orEmpty()),
                    genres = if (genre >= 0) namesIn(cursor.getString(genre)) else genres[cursor.getLong(id)].orEmpty(),
                    modifiedAt = cursor.getLong(modified),
                    isSpoken = spoken.any { cursor.getInt(it) != 0 },
                    composers = namesIn(cursor.getString(composer).known()),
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
        const val GENRE = "genre"

        /** Android does not count what is in its folders for these as music. */
        val spokenColumns = listOfNotNull(
            MediaStore.Audio.Media.IS_PODCAST,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaStore.Audio.Media.IS_AUDIOBOOK else null,
        )
        val isListenedTo = (spokenColumns + MediaStore.Audio.Media.IS_MUSIC).joinToString(" OR ") { "$it != 0" }

        val hasGenre = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    }
}
