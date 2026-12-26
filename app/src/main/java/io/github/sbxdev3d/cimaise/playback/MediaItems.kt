package io.github.sbxdev3d.cimaise.playback

import android.content.ContentUris
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import io.github.sbxdev3d.cimaise.data.PlayedTrack
import io.github.sbxdev3d.cimaise.data.Track
import io.github.sbxdev3d.cimaise.data.keepsPlace

private const val ALBUM_ID = "album_id"
private const val BAND = "band"
private const val DURATION = "duration_ms"
private const val KEEPS_PLACE = "keeps_place"

private val albumArtBase = "content://media/external/audio/albumart".toUri()

fun albumArt(albumId: Long): Uri = ContentUris.withAppendedId(albumArtBase, albumId)

fun trackUri(trackId: Long): Uri =
    ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, trackId)

fun Track.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id.toString())
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            // Without it, Android shows the cover that is in the file.
            .setArtworkUri(if (id > 0) albumArt(albumId) else null)
            .setExtras(
                Bundle().apply {
                    putLong(ALBUM_ID, albumId)
                    putString(BAND, band)
                    putLong(DURATION, durationMs)
                    putBoolean(KEEPS_PLACE, keepsPlace)
                },
            )
            .build(),
    )
    .build()

/** Media3 leaves the address out of what the screens send, and [PlaybackService] puts it back. */
fun MediaItem.withAddress(): MediaItem? {
    val id = mediaId.toLongOrNull() ?: return null
    val address = if (id < 0) OpenedFiles.find(id) else trackUri(id)
    return address?.let { buildUpon().setUri(it).build() }
}

val MediaItem.albumId: Long get() = mediaMetadata.extras?.getLong(ALBUM_ID) ?: 0
val MediaItem.band: String get() = mediaMetadata.extras?.getString(BAND).orEmpty()
val MediaItem.trackDurationMs: Long get() = mediaMetadata.extras?.getLong(DURATION) ?: 0

/** Listening goes on from where it stopped. */
val MediaItem.keepsPlace: Boolean get() = mediaMetadata.extras?.getBoolean(KEEPS_PLACE) ?: false
val MediaItem.title: String get() = mediaMetadata.title?.toString().orEmpty()
val MediaItem.artist: String get() = mediaMetadata.artist?.toString().orEmpty()

fun MediaItem.toPlayedTrack() =
    PlayedTrack(mediaId.toLongOrNull() ?: 0, title, artist, mediaMetadata.albumTitle?.toString().orEmpty(), trackDurationMs)
