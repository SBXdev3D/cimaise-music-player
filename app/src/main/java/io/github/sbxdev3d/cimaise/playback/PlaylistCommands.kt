package io.github.sbxdev3d.cimaise.playback

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.os.BundleCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaLibraryInfo
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.SessionCommand

private const val FROM = "from"
private const val TO = "to"
private const val ITEMS = "items"
private const val PLACE = "place"
private const val PLAY_IF_ENDED = "play_if_ended"

/** What the screens ask [PlaybackService] beyond the standard player controls. See [Playlist]. */
@OptIn(UnstableApi::class)
object PlaylistCommands {
    val Move = SessionCommand("io.github.sbxdev3d.cimaise.MOVE", Bundle.EMPTY)
    val Insert = SessionCommand("io.github.sbxdev3d.cimaise.INSERT", Bundle.EMPTY)

    /** Holds a [Sleep], or nothing to turn the timer off. */
    val SetSleep = SessionCommand("io.github.sbxdev3d.cimaise.SLEEP", Bundle.EMPTY)

    fun move(from: Int, to: Int) = Bundle().apply {
        putInt(FROM, from)
        putInt(TO, to)
    }

    fun insert(items: List<MediaItem>, position: Int, place: Int?, playIfEnded: Boolean) = Bundle().apply {
        putParcelableArrayList(ITEMS, ArrayList(items.map { it.toBundle(MediaLibraryInfo.INTERFACE_VERSION) }))
        putInt(TO, position)
        if (place != null) putInt(PLACE, place)
        putBoolean(PLAY_IF_ENDED, playIfEnded)
    }

    /** False when the command is unknown. */
    fun run(command: SessionCommand, args: Bundle, playlist: Playlist, sleep: SleepTimer): Boolean {
        when (command) {
            Move -> playlist.move(args.getInt(FROM), args.getInt(TO))
            Insert -> playlist.insert(
                items = BundleCompat.getParcelableArrayList(args, ITEMS, Bundle::class.java).orEmpty()
                    .mapNotNull { MediaItem.fromBundle(it, MediaLibraryInfo.INTERFACE_VERSION).withAddress() },
                position = args.getInt(TO),
                place = if (args.containsKey(PLACE)) args.getInt(PLACE) else null,
                playIfEnded = args.getBoolean(PLAY_IF_ENDED),
            )
            SetSleep -> sleep.set(Sleep.fromBundle(args))
            else -> return false
        }
        return true
    }
}
