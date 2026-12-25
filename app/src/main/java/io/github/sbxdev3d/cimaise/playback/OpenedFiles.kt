package io.github.sbxdev3d.cimaise.playback

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.media3.common.MediaItem
import java.util.concurrent.ConcurrentHashMap

/**
 * The files that other apps gave Cimaise to play and that are not in the library, until the app stops. Their
 * numbers are below zero. Another app connected to the session can only ask for these by number, so
 * [PlaybackService] never opens an address that it is given.
 */
object OpenedFiles {
    private val files = ConcurrentHashMap<Long, Uri>()

    @Synchronized
    fun add(file: Uri): Long = files.entries.firstOrNull { it.value == file }?.key
        ?: (-1L - files.size).also { files[it] = file }

    fun find(id: Long): Uri? = files[id]

    /** The right to read the file ends with the screen it was opened in. The service needs it for longer. */
    fun keepReadable(context: Context, file: Uri) {
        try {
            context.startService(
                Intent(context, PlaybackService::class.java)
                    .setData(file)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            )
        } catch (_: SecurityException) {
            // It can be played for as long as the screen is there.
        } catch (_: IllegalStateException) {
            // The app was left in the meantime.
        }
    }
}

/** False for a file opened from another app, which has no history and cannot be found again later. */
val MediaItem.isInLibrary: Boolean get() = (mediaId.toLongOrNull() ?: 0) > 0
