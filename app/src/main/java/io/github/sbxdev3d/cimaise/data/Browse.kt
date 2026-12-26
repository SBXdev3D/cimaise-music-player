package io.github.sbxdev3d.cimaise.data

import java.util.Locale
import kotlin.random.Random

/** The albums with music of a genre, by a composer or of a year. [tracks] leaves out the rest of those albums. */
data class Group(val name: String, val albums: List<Album>, val tracks: List<Track>)

/** What is in one folder of the phone. */
data class FolderContent(
    val path: String,
    val folders: List<Folder>,
    /** Those that are in the folder itself. */
    val tracks: List<Track>,
    /** Those of the folders inside it too, one folder after the other. */
    val allTracks: List<Track>,
) {
    val name: String get() = path.substringAfterLast('/')
}

/** The library by genre, composer, year and folder. */
class Browse(private val library: Library) {

    /** In alphabetical order. "rock" and "Rock" are the same one. */
    val genres: List<Group> = groups { it.genres }

    /** In alphabetical order. */
    val composers: List<Group> = groups { it.composers }

    /** The latest first. */
    val years: List<Group> = library.albums.filter { it.year > 0 }
        .groupBy { it.year }
        .toSortedMap(reverseOrder())
        .map { (year, albums) -> group(year.toString(), albums.sortedByName { it.title }) { true } }

    /** By the [names] in the files, which can be written in several ways. */
    private fun groups(names: (Track) -> List<String>): List<Group> {
        val spellings = HashMap<String, HashMap<String, Int>>()
        val albums = HashMap<String, LinkedHashSet<Album>>()
        for (album in library.albums.sortedBy(AlbumSort.Band)) {
            for (name in album.tracks.flatMap(names)) {
                val key = name.key()
                spellings.getOrPut(key, ::HashMap).merge(name, 1, Int::plus)
                albums.getOrPut(key, ::LinkedHashSet).add(album)
            }
        }
        return albums.map { (key, found) ->
            // The spelling used most often. Of two as common, the one with the capitals, which come first.
            val name = spellings.getValue(key).entries.minWith(compareBy({ -it.value }, { it.key })).key
            group(name, found.toList()) { track -> names(track).any { it.key() == key } }
        }.sortedByName { it.name }
    }

    fun genre(name: String): Group? = genres.firstOrNull { it.name == name }
    fun composer(name: String): Group? = composers.firstOrNull { it.name == name }
    fun year(name: String): Group? = years.firstOrNull { it.name == name }

    /** An empty [path] stands for the whole phone. */
    fun folder(path: String): FolderContent {
        val inside = if (path.isEmpty()) "" else "$path/"
        val byPath = library.albums.flatMap { it.tracks }
            .filter { it.path == path || it.path.startsWith(inside) }
            .groupBy { it.path }
        val counts = HashMap<String, Int>()
        for ((folder, tracks) in byPath) {
            if (folder != path) counts.merge(folder.removePrefix(inside).substringBefore('/'), tracks.size, Int::plus)
        }
        return FolderContent(
            path,
            counts.map { (name, count) -> Folder(name, count) }.sortedByName { it.name },
            byPath[path].orEmpty().inOrder(),
            byPath.toList().sortedByName { it.first }.flatMap { it.second.inOrder() },
        )
    }

    private fun group(name: String, albums: List<Album>, isIn: (Track) -> Boolean) =
        Group(name, albums, albums.flatMap { it.tracks }.filter(isIn))

    private fun String.key() = lowercase(Locale.ROOT)

    /** A folder with one album follows its numbers. In a mix, the numbers mean nothing. */
    private fun List<Track>.inOrder(): List<Track> =
        if (distinctBy { it.albumId }.size == 1) sortedWith(compareBy({ it.number }, { it.title })) else sortedByName { it.title }
}

/** "Rock; Pop" is two genres. Composers are written in the same way. */
fun namesIn(tag: String?): List<String> =
    tag.orEmpty().split(';', '\u0000').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

private const val QUIET_MS = 90L * 24 * 3600 * 1000

/**
 * Up to [count] albums left alone for three months, those that were listened to the most before all others.
 * An album never played counts from the day it was added. Changes with [day], and only then.
 */
fun rediscover(albums: List<Album>, listens: List<AlbumListens>, nowMs: Long, day: Long, count: Int = 8): List<Album> {
    val known = listens.associateBy { it.albumId }
    val (played, never) = albums.filter { (known[it.id]?.lastAt ?: (it.addedAt * 1000)) < nowMs - QUIET_MS }
        .sortedBy { it.id }
        .partition { it.id in known }
    val chance = Random(day)
    // A choice among the most played, so that they are not the same every day.
    val loved = played.sortedByDescending { known.getValue(it.id).totalMs }.take(count * 3).shuffled(chance)
    return (loved + never.shuffled(chance)).take(count)
}
