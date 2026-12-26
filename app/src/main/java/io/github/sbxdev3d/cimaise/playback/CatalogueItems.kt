package io.github.sbxdev3d.cimaise.playback

import android.app.SearchManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import io.github.sbxdev3d.cimaise.CimaiseApp
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.Album
import io.github.sbxdev3d.cimaise.data.Band
import io.github.sbxdev3d.cimaise.data.Catalogue
import io.github.sbxdev3d.cimaise.data.Catalogue.Ids
import io.github.sbxdev3d.cimaise.data.Library
import io.github.sbxdev3d.cimaise.data.PlaylistOnPhone
import io.github.sbxdev3d.cimaise.data.PlaylistToHear
import io.github.sbxdev3d.cimaise.data.SearchResults
import io.github.sbxdev3d.cimaise.data.Track
import io.github.sbxdev3d.cimaise.data.TrackFinder
import io.github.sbxdev3d.cimaise.data.VoiceRequest
import io.github.sbxdev3d.cimaise.data.autoPlaylists
import io.github.sbxdev3d.cimaise.data.sortedByName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The library as it is now, with the settings of the app. */
suspend fun CimaiseApp.readCatalogue(): Catalogue {
    val music = try {
        library.load(settings.minSeconds.value * 1000L, settings.excludedFolders.value)
    } catch (_: SecurityException) {
        // The app was not given access to the music yet.
        return Catalogue(Library(), emptyList())
    }
    val finder = TrackFinder(music.tracks)
    val (favourites, named) = playlists.all().map { PlaylistOnPhone.of(it, finder) }.sortedByName { it.name }
        .partition { it.isFavourites }
    fun List<PlaylistOnPhone>.toHear() =
        map { PlaylistToHear(it.id, if (it.isFavourites) getString(R.string.favourite_tracks) else it.name, it.tracks) }
    val filled = autoPlaylists(music.library, plays.trackListens().first())
        .map { PlaylistToHear(it.kind.id, getString(it.kind.label), it.tracks) }
    return Catalogue(music.library, favourites.toHear() + filled + named.toHear())
}

/** What the assistant puts in its request, whether it opens the app or speaks to the service. */
fun voiceRequest(words: String?, details: Bundle?): VoiceRequest {
    @Suppress("DEPRECATION") // Assistants still send it, and there is no other name for it.
    val playlist = details?.getString(MediaStore.EXTRA_MEDIA_PLAYLIST)
    val focus = details?.getString(MediaStore.EXTRA_MEDIA_FOCUS)
    return VoiceRequest(
        words = words ?: details?.getString(SearchManager.QUERY).orEmpty(),
        title = details?.getString(MediaStore.EXTRA_MEDIA_TITLE),
        album = details?.getString(MediaStore.EXTRA_MEDIA_ALBUM),
        band = details?.getString(MediaStore.EXTRA_MEDIA_ARTIST),
        genre = details?.getString(MediaStore.EXTRA_MEDIA_GENRE),
        playlist = playlist.takeIf { focus == null || focus == @Suppress("DEPRECATION") MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE },
    )
}

/** Shows the library to a car, one list at a time. */
@OptIn(UnstableApi::class)
class CatalogueItems(private val app: CimaiseApp, private val scope: CoroutineScope) {

    private val reading = Mutex()
    private var known: Catalogue? = null
    private var following = false

    /** Called with the name of each list that may have changed. */
    var onChange: (String) -> Unit = {}

    suspend fun catalogue(): Catalogue = reading.withLock {
        known ?: app.readCatalogue().also {
            // Without access to the music there is nothing to follow, and it may be given at any time.
            if (it.library.albums.isEmpty()) return@also
            known = it
            follow()
        }
    }

    private fun follow() {
        if (following) return
        following = true
        scope.launch {
            merge(
                app.library.changes(),
                app.playlists.follow().drop(1),
                app.settings.minSeconds.drop(1),
                app.settings.excludedFolders.drop(1),
            ).collect {
                reading.withLock { known = null }
                listOf(Ids.ALBUMS, Ids.BANDS, Ids.PLAYLISTS).forEach(onChange)
            }
        }
        // For the playlists that fill themselves.
        scope.launch {
            app.plays.trackListens().drop(1).collect {
                reading.withLock { known = null }
                onChange(Ids.PLAYLISTS)
            }
        }
    }

    fun root(): MediaItem = list(Ids.ROOT, app.getString(R.string.app_name))

    /** Null when [parent] stands for nothing. */
    suspend fun children(parent: String): List<MediaItem>? {
        if (parent == Ids.ROOT) {
            return listOf(
                list(Ids.ALBUMS, app.getString(R.string.albums), icon = icon(R.drawable.ic_albums), grid = true),
                list(Ids.BANDS, app.getString(R.string.bands), icon = icon(R.drawable.ic_bands), grid = true),
                list(Ids.PLAYLISTS, app.getString(R.string.saved_playlists), icon = icon(R.drawable.ic_saved)),
            )
        }
        val catalogue = catalogue()
        val library = catalogue.library
        when (parent) {
            Ids.ALBUMS -> return library.albums.sortedByName { it.title }.map(::item)
            Ids.BANDS -> return library.bands.map(::item)
            Ids.PLAYLISTS -> return listOf(choice(Ids.EVERYTHING, app.getString(R.string.shuffle_everything), icon = icon(R.drawable.ic_shuffle))) +
                catalogue.playlists.map { list(Ids.playlist(it.id), it.name, icon = it.tracks.firstOrNull()?.let(::cover)) }
        }
        library.albums.firstOrNull { Ids.album(it.id) == parent }?.let { album ->
            return listOf(shuffle(parent)) + album.tracks.map { item(it, Ids.track(it)) }
        }
        library.bands.firstOrNull { Ids.band(it.name) == parent }?.let { band ->
            return listOf(shuffle(parent)) + band.albums.map(::item)
        }
        catalogue.playlists.firstOrNull { Ids.playlist(it.id) == parent }?.let { playlist ->
            if (playlist.tracks.isEmpty()) return emptyList()
            return listOf(shuffle(parent)) + playlist.tracks.mapIndexed { i, it -> item(it, Ids.track(playlist.id, i, it)) }
        }
        return null
    }

    suspend fun search(words: String): List<MediaItem> {
        val found: SearchResults = catalogue().search(words)
        return found.bands.map(::item) + found.albums.map(::item) + found.tracks.map { item(it, Ids.track(it)) }
    }

    /** A list that can be opened, or a track, by its name. */
    suspend fun find(id: String): MediaItem? {
        if (id == Ids.ROOT) return root()
        val catalogue = catalogue()
        return children(Ids.ROOT)?.firstOrNull { it.mediaId == id }
            ?: catalogue.library.albums.firstOrNull { Ids.album(it.id) == id }?.let(::item)
            ?: catalogue.library.bands.firstOrNull { Ids.band(it.name) == id }?.let(::item)
            ?: children(Ids.PLAYLISTS)?.firstOrNull { it.mediaId == id }
            ?: catalogue.choose(id)?.let { item(it.tracks[it.start], id) }
    }

    /** Lets another app see the covers, and nothing else. */
    fun showCoversTo(packageName: String) {
        if (packageName == app.packageName) return
        try {
            app.grantUriPermission(
                packageName,
                CoverProvider.all(app),
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION,
            )
        } catch (_: SecurityException) {
            // The lists are shown without them.
        }
    }

    private fun item(album: Album) = list(Ids.album(album.id), album.title, album.band, cover(album.tracks.first()))

    private fun item(band: Band) = list(Ids.band(band.name), band.name, icon = cover(band.albums.first().tracks.first()), grid = true)

    private fun item(track: Track, id: String) = choice(id, track.title, track.artist, cover(track))

    private fun shuffle(parent: String) = choice(Ids.SHUFFLE + parent, app.getString(R.string.shuffle), icon = icon(R.drawable.ic_shuffle))

    private fun cover(track: Track): Uri = CoverProvider.of(app, track.albumId)

    private fun icon(id: Int): Uri = Uri.Builder().scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
        .authority(app.packageName).appendPath(id.toString()).build()

    /** Something that opens a list. [grid] is for lists of covers. */
    private fun list(id: String, title: String, subtitle: String? = null, icon: Uri? = null, grid: Boolean = false) =
        item(id, title, subtitle, icon, isList = true) {
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                if (grid) MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM else MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
            )
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
        }

    /** Something that plays at once. */
    private fun choice(id: String, title: String, subtitle: String? = null, icon: Uri? = null) =
        item(id, title, subtitle, icon, isList = false) { }

    private fun item(id: String, title: String, subtitle: String?, icon: Uri?, isList: Boolean, style: Bundle.() -> Unit) =
        MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setArtist(subtitle)
                    .setArtworkUri(icon)
                    .setIsBrowsable(isList)
                    .setIsPlayable(!isList)
                    .setExtras(Bundle().apply(style))
                    .build(),
            )
            .build()
}
