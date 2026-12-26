package io.github.sbxdev3d.cimaise.data

import java.text.Collator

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
    /** The folder that holds the file, such as "Music/Halden Row", or empty when it is in none. */
    val path: String = "",
    /** As written in the file. There can be several, or none. */
    val genres: List<String> = emptyList(),
    /** Changes when the file does. */
    val modifiedAt: Long = 0,
    /** From the folder that Android keeps for audiobooks, or the one for podcasts. */
    val isSpoken: Boolean = false,
    /** As written in the file. There can be several, or none. */
    val composers: List<String> = emptyList(),
) {
    /** The top one of the folders that hold the file. */
    val folder: String get() = path.substringBefore('/')

    /** 0 when the file does not say. */
    val disc: Int get() = number / 1000
    val numberOnDisc: Int get() = number % 1000
}

data class Album(
    val id: Long,
    val title: String,
    val band: String,
    val year: Int,
    val addedAt: Long,
    val tracks: List<Track>,
) {
    val durationMs: Long get() = tracks.sumOf { it.durationMs }
    val hasSeveralDiscs: Boolean get() = tracks.first().disc != tracks.last().disc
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

    val allTracks: List<Track> get() = albums.flatMap { it.tracks }

    fun album(id: Long): Album? = albumsById[id]
    fun band(name: String): Band? = bandsByName[name]
}

enum class AlbumSort { Recent, Title, Band }

enum class BandSort { Year, Title }

/** A top folder of the phone or its memory card, with the music it holds. */
data class Folder(val name: String, val trackCount: Int)

fun foldersOf(tracks: List<Track>): List<Folder> =
    tracks.groupingBy { it.folder }.eachCount().map { (name, count) -> Folder(name, count) }.sortedByName { it.name }

private val storageRoot = Regex("^/storage/(emulated/\\d+|[^/]+)/")

/** "Music/Halden Row" for "Music/Halden Row/", and for the full address that Android 9 and earlier give. */
fun folderPath(path: String): String =
    path.replace(storageRoot, "").trimStart('/').substringBeforeLast('/', missingDelimiterValue = "")

/** In the order of the phone's language: "Émilie" comes between "Elena" and "Fanny". */
fun <T> Iterable<T>.sortedByName(name: (T) -> String): List<T> {
    val order = Collator.getInstance()
    return map { it to order.getCollationKey(name(it)) }.sortedBy { it.second }.map { it.first }
}

/** The band an album goes under: the one credited for at least half of it, or else [various]. */
private fun bandOf(tracks: List<Track>, various: String): String {
    val (band, count) = tracks.groupingBy { it.band }.eachCount().maxBy { it.value }
    return if (count * 2 >= tracks.size) band else various
}

/** Groups tracks into albums and bands. [various] stands for the bands of a compilation. */
fun buildLibrary(tracks: List<Track>, various: String = "Various artists"): Library {
    val albums = tracks.groupBy { it.albumId }.map { (id, albumTracks) ->
        val ordered = albumTracks.sortedWith(compareBy({ it.number }, { it.title.lowercase() }))
        Album(
            id = id,
            title = ordered.first().album,
            band = bandOf(ordered, various),
            year = ordered.maxOf { it.year },
            addedAt = ordered.maxOf { it.addedAt },
            tracks = ordered,
        )
    }
    val bands = albums.groupBy { it.band }
        .map { (name, bandAlbums) -> Band(name, bandAlbums.sortedByDescending { it.year }) }
        .sortedByName { it.name }
    return Library(albums.sortedByDescending { it.addedAt }, bands)
}

fun List<Album>.sortedBy(sort: AlbumSort): List<Album> = when (sort) {
    AlbumSort.Recent -> sortedByDescending { it.addedAt }
    AlbumSort.Title -> sortedByName { it.title }
    AlbumSort.Band -> sortedBy { it.year }.sortedByName { it.band }
}

fun List<Album>.sortedBy(sort: BandSort): List<Album> = when (sort) {
    BandSort.Year -> sortedByDescending { it.year }
    BandSort.Title -> sortedByName { it.title }
}
