package io.github.sbxdev3d.cimaise.data

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.random.Random

/** With fewer tracks to choose from, the closest are not close. */
const val MIN_PRINTS = 30
private const val LENGTH = 30

/** How many are added at the end of a playlist. */
private const val NEXT = 10
private const val MOST_OF_A_BAND = 4

/** Against how many tracks each one is held, to know how far it is from most. */
private const val REFERENCES = 150
private const val REST_WEIGHT = 0.8f

/** What the attacks and the energy, the pulse, the tempo and the harmony count for. Chosen on 2,900 tracks. */
private val WEIGHTS = listOf(0.9f, 0.9f, 0.6f, 0.9f)

/** Finds the tracks that sound close to each other, from what a [SoundPrinter] found in each. */
class Likeness(prints: Map<Long, FloatArray>) {

    private class Sound(val tone: FloatArray, val varies: FloatArray, val opposite: FloatArray, val rest: FloatArray) {
        /** How far it is from most tracks. */
        var usual = 0f
        var spread = 1f
    }

    private val places = HashMap<Long, Int>(prints.size * 2)
    private val ids: LongArray
    private val sounds: List<Sound>
    private var toneScale = 1f
    private var restScale = 1f

    init {
        val usable = prints.entries.mapNotNull { (id, print) -> invert(print)?.let { Triple(id, print, it) } }.sortedBy { it.first }
        ids = LongArray(usable.size) { usable[it].first }
        ids.forEachIndexed { place, id -> places[id] = place }
        val rests = rests(usable.map { it.second })
        sounds = usable.mapIndexed { place, (_, print, opposite) ->
            Sound(print.copyOf(TONES), print.copyOfRange(TONES, TONE_SIZE).withFloor(), opposite, rests[place])
        }
        if (sounds.size > 2) hold()
    }

    /** Makes the distances of different kinds, and those of each track, comparable. */
    private fun hold() {
        // Always the same, so that the same track gets the same answer.
        val references = sounds.shuffled(Random(1)).take(REFERENCES)
        val pairs = references.zipWithNext() + (references.last() to references.first())
        toneScale = 1 / max(1e-6f, spread(pairs.map { (a, b) -> tone(a, b) }))
        restScale = REST_WEIGHT / max(1e-6f, spread(pairs.map { (a, b) -> rest(a, b) }))
        for (sound in sounds) {
            val distances = references.mapNotNull { if (it === sound) null else distance(sound, it) }
            sound.usual = distances.average().toFloat()
            sound.spread = max(1e-6f, spread(distances))
        }
    }

    /**
     * The other tracks, the closest first. Both must be closer than usual: otherwise a few plain tracks would be
     * close to everything.
     */
    fun closest(id: Long): List<Long> {
        val one = sounds[places[id] ?: return emptyList()]
        val scores = FloatArray(sounds.size) {
            val other = sounds[it]
            val distance = distance(one, other)
            (distance - one.usual) / one.spread + (distance - other.usual) / other.spread
        }
        return sounds.indices.filter { sounds[it] !== one }.sortedBy { scores[it] }.map { ids[it] }
    }

    private fun distance(a: Sound, b: Sound) = tone(a, b) * toneScale + rest(a, b) * restScale

    /** How badly each would pass for the other, were all its moments mixed up. */
    private fun tone(a: Sound, b: Sound): Float {
        var sum = -2f * TONES
        var place = 0
        for (i in 0 until TONES) {
            val di = a.tone[i] - b.tone[i]
            for (j in 0..i) {
                val twice = if (i == j) 1f else 2f
                val both = a.opposite[place] + b.opposite[place]
                sum += twice * (a.opposite[place] * b.varies[place] + b.opposite[place] * a.varies[place] +
                    both * di * (a.tone[j] - b.tone[j]))
                place++
            }
        }
        return ln(1 + sqrt(max(0f, sum)))
    }

    private fun rest(a: Sound, b: Sound): Float {
        var sum = 0f
        for (i in a.rest.indices) sum += (a.rest[i] - b.rest[i]).let { it * it }
        return sqrt(sum)
    }
}

private fun spread(values: List<Float>): Float {
    val middle = values.average()
    return sqrt(values.sumOf { (it - middle) * (it - middle) } / values.size).toFloat()
}

/** Each number against the others of the same kind, so that none counts more for being larger. */
private fun rests(prints: List<FloatArray>): List<FloatArray> {
    val weights = REST_SIZES.flatMapIndexed { kind, size -> List(size) { WEIGHTS[kind] / sqrt(size.toFloat()) } }
    val scaled = List(prints.size) { FloatArray(weights.size) }
    for (i in weights.indices) {
        val values = prints.map { it[TONE_SIZE + i] }
        val middle = values.average().toFloat()
        val spread = max(1e-9f, if (values.isEmpty()) 1f else spread(values))
        for (place in values.indices) scaled[place][i] = ((values[place] - middle) / spread).coerceIn(-3f, 3f) * weights[i]
    }
    return scaled
}

/** A track that never varies is hard to compare. */
private fun FloatArray.withFloor() = also { for (i in 0 until TONES) it[i * (i + 3) / 2] += 0.01f }

/** The opposite of how the tones vary together, by Cholesky's method. Null when there is none. */
private fun invert(print: FloatArray): FloatArray? {
    val varies = print.copyOfRange(TONES, TONE_SIZE).withFloor()
    fun at(i: Int, j: Int) = i * (i + 1) / 2 + j
    val lower = DoubleArray(varies.size)
    for (i in 0 until TONES) for (j in 0..i) {
        var sum = varies[at(i, j)].toDouble()
        for (k in 0 until j) sum -= lower[at(i, k)] * lower[at(j, k)]
        lower[at(i, j)] = if (i == j) sqrt(sum.takeIf { it > 1e-12 } ?: return null) else sum / lower[at(j, j)]
    }
    val under = DoubleArray(varies.size)
    for (j in 0 until TONES) for (i in j until TONES) {
        var sum = if (i == j) 1.0 else 0.0
        for (k in j until i) sum -= lower[at(i, k)] * under[at(k, j)]
        under[at(i, j)] = sum / lower[at(i, i)]
    }
    return FloatArray(varies.size).also {
        for (i in 0 until TONES) for (j in 0..i) {
            it[at(i, j)] = (i until TONES).sumOf { k -> under[at(k, i)] * under[at(k, j)] }.toFloat()
        }
    }
}

/**
 * [track], then those that sound close to it. [closest] are in order. A band comes back a few times at most, and a
 * song only once, even when it is also on a compilation.
 */
fun moreLike(track: Track, closest: List<Track>, length: Int = LENGTH, mostOfABand: Int = MOST_OF_A_BAND): List<Track> {
    val bands = HashMap<String, Int>()
    val songs = hashSetOf(track.song)
    val chosen = closest.filter { songs.add(it.song) && bands.merge(it.band, 1, Int::plus)!! <= mostOfABand }
    // In a collection of few bands, they fill what is left.
    val kept = chosen.take(length - 1).toSet()
    val songsKept = kept.mapTo(hashSetOf(track.song)) { it.song }
    val others = closest.filter { it !in kept && songsKept.add(it.song) }
    return listOf(track) + kept + others.take(length - 1 - kept.size)
}

/** What to play after [heard], to stay close to [track]. */
fun nextLike(track: Track, closest: List<Track>, heard: List<Track>): List<Track> {
    val songs = heard.mapTo(HashSet()) { it.song }
    return moreLike(track, closest.filter { it.song !in songs }, NEXT + 1, mostOfABand = 2).drop(1)
}

private val Track.song get() = artist.lowercase() to title.lowercase()
