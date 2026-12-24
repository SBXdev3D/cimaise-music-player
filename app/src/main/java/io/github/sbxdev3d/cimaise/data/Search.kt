package io.github.sbxdev3d.cimaise.data

import java.text.Normalizer
import java.util.Locale

data class SearchResults(
    val albums: List<Album> = emptyList(),
    val bands: List<Band> = emptyList(),
    val tracks: List<Track> = emptyList(),
) {
    val isEmpty: Boolean get() = albums.isEmpty() && bands.isEmpty() && tracks.isEmpty()
}

/** The names of a library, prepared once so that each letter typed only has to compare them. */
class SearchIndex(library: Library) {

    /** [name] is what the entry is called, and [all] adds who made it. */
    private class Entry<T>(val item: T, val name: String, val all: String)

    private fun <T> List<T>.entries(name: (T) -> String, credit: (T) -> String) = map {
        val words = name(it).forSearch()
        Entry(it, words, "$words ${credit(it).forSearch()}")
    }

    private val albums = library.albums.sortedBy { it.title.lowercase() }.entries({ it.title }, { it.band })
    private val bands = library.bands.entries({ it.name }, { "" })
    private val tracks = library.albums.flatMap { it.tracks }.sortedBy { it.title.lowercase() }
        .entries({ it.title }, { it.artist })

    /**
     * Finds the entries that hold every word of [query], at least one of them in the name: "halo beyonce"
     * finds the track, while "beyonce" alone finds the band and not each of her tracks.
     */
    fun search(query: String): SearchResults {
        val text = query.forSearch()
        val words = text.split(' ').filter(String::isNotEmpty)
        if (words.isEmpty()) return SearchResults()
        return SearchResults(albums.matching(text, words), bands.matching(text, words), tracks.matching(text, words))
    }

    /** Names that start with the query come first, then those with a word that does. */
    private fun <T> List<Entry<T>>.matching(text: String, words: List<String>): List<T> =
        filter { entry -> words.all { it in entry.all } && words.any { it in entry.name } }
            .sortedBy {
                when {
                    it.name.startsWith(text) -> 0
                    " $text" in it.name -> 1
                    else -> 2
                }
            }
            .map { it.item }
}

private val accents = Regex("\\p{Mn}+")
private val punctuation = Regex("[\\p{P}\\p{S}]+")
private val spaces = Regex("\\s+")

/** Letters that Unicode does not see as a plain letter with an accent. */
private val letters = mapOf(
    'ß' to "ss", 'æ' to "ae", 'œ' to "oe", 'ø' to "o", 'ł' to "l", 'đ' to "d", 'ð' to "d", 'þ' to "th", 'ı' to "i",
)

/** Without capitals, accents or punctuation: "Beyoncé" becomes "beyonce", and "AC/DC" becomes "acdc". */
fun String.forSearch(): String {
    val plain = Normalizer.normalize(this, Normalizer.Form.NFKD).replace(accents, "").lowercase(Locale.ROOT)
        .let { text -> if (text.any(letters::containsKey)) text.map { letters[it] ?: it }.joinToString("") else text }
    // Some names are nothing but signs, such as "!!!".
    return plain.replace(punctuation, "").ifBlank { plain }.replace(spaces, " ").trim()
}
