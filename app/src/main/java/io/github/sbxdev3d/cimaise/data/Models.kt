package io.github.sbxdev3d.cimaise.data

data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    /** The album artist when the file has one, otherwise the track artist. */
    val band: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    /** Disc number * 1000 + track number, as Android stores it. */
    val number: Int,
    val year: Int,
    val addedAt: Long,
)

data class Album(
    val id: Long,
    val title: String,
    val band: String,
    val year: Int,
    val addedAt: Long,
    val tracks: List<Track>,
) {
    val durationMs: Long get() = tracks.sumOf { it.durationMs }
}

data class Band(
    val name: String,
    val albums: List<Album>,
)

data class Library(
    val albums: List<Album> = emptyList(),
    val bands: List<Band> = emptyList(),
) {
    private val albumsById = albums.associateBy { it.id }
    private val bandsByName = bands.associateBy { it.name }

    fun album(id: Long): Album? = albumsById[id]
    fun band(name: String): Band? = bandsByName[name]
}

enum class AlbumSort { Recent, Title, Band }

/** Groups tracks into albums and bands. */
fun buildLibrary(tracks: List<Track>): Library {
    val albums = tracks.groupBy { it.albumId }.map { (id, albumTracks) ->
        val ordered = albumTracks.sortedWith(compareBy({ it.number }, { it.title.lowercase() }))
        Album(
            id = id,
            title = ordered.first().album,
            // On a compilation, the band credited most often stands for the album.
            band = ordered.groupingBy { it.band }.eachCount().maxBy { it.value }.key,
            year = ordered.maxOf { it.year },
            addedAt = ordered.maxOf { it.addedAt },
            tracks = ordered,
        )
    }
    val bands = albums.groupBy { it.band }
        .map { (name, bandAlbums) -> Band(name, bandAlbums.sortedByDescending { it.year }) }
        .sortedBy { it.name.lowercase() }
    return Library(albums.sortedByDescending { it.addedAt }, bands)
}

fun List<Album>.sortedBy(sort: AlbumSort): List<Album> = when (sort) {
    AlbumSort.Recent -> sortedByDescending { it.addedAt }
    AlbumSort.Title -> sortedBy { it.title.lowercase() }
    AlbumSort.Band -> sortedWith(compareBy({ it.band.lowercase() }, { it.year }))
}
