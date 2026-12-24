package io.github.sbxdev3d.cimaise.playback

import androidx.media3.common.Player
import androidx.media3.common.Timeline
import kotlin.random.Random

/** A random order of [count] tracks that begins with [first], so every other track is still to come. */
fun shuffledFrom(first: Int, count: Int, random: Random = Random): IntArray =
    (listOf(first) + (0 until count).minus(first).shuffled(random)).toIntArray()

/** The order in which tracks are played, found by following [next] from [first] until it leaves [count]. */
fun playOrder(first: Int, count: Int, next: (Int) -> Int): List<Int> =
    generateSequence(first.takeIf { it in 0 until count }) { current -> next(current).takeIf { it in 0 until count } }
        .take(count)
        .toList()

fun <T> List<T>.moved(from: Int, to: Int): List<T> = toMutableList().apply { add(to, removeAt(from)) }

/**
 * The play order after [count] tracks were added to the player's list at [place], to be played from
 * [position] on. Places after the new tracks have moved up.
 */
fun List<Int>.withInserted(place: Int, count: Int, position: Int): List<Int> =
    map { if (it >= place) it + count else it }.toMutableList().apply { addAll(position, List(count) { place + it }) }

/** What is left to hear from [index] on. */
fun remainingMs(durations: List<Long>, index: Int, positionMs: Long): Long =
    (durations.drop(index).sum() - positionMs).coerceAtLeast(0)

/** Tells apart the copies of a track that is in the playlist more than once. */
fun rowKeys(ids: List<String>): List<String> {
    val seen = mutableMapOf<String, Int>()
    return ids.map { id -> "$id#${seen.merge(id, 1, Int::plus)}" }
}

fun Timeline.playOrder(shuffled: Boolean): List<Int> =
    playOrder(getFirstWindowIndex(shuffled), windowCount) {
        getNextWindowIndex(it, Player.REPEAT_MODE_OFF, shuffled)
    }
