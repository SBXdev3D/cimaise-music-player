package io.github.sbxdev3d.cimaise.playback

import kotlin.random.Random

/** A random order of [count] tracks that begins with [first], so every other track is still to come. */
fun shuffledFrom(first: Int, count: Int, random: Random = Random): IntArray =
    (listOf(first) + (0 until count).minus(first).shuffled(random)).toIntArray()

/** The order in which tracks are played, found by following [next] from [first] until it leaves [count]. */
fun playOrder(first: Int, count: Int, next: (Int) -> Int): List<Int> =
    generateSequence(first.takeIf { it in 0 until count }) { current -> next(current).takeIf { it in 0 until count } }
        .take(count)
        .toList()
