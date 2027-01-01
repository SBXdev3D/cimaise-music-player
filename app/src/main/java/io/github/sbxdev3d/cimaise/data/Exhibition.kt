package io.github.sbxdev3d.cimaise.data

/** What the exhibition mode shows. [wall] is for when nothing plays: otherwise, one cover at a time. */
data class ExhibitionSettings(val wall: Boolean = true, val clock: Boolean = true)

/** What hangs from one place of the rail, [width] wide with its frame. */
enum class Hanging(val width: Int, val pictures: Int) {
    Large(318, 1),
    Medium(194, 1),

    /** With room for the clock above or beneath. */
    MediumLow(194, 1),
    Small(140, 1),

    /** Two small ones, one under the other. */
    Pair(140, 2),
}

/** An endless row of pictures: [pattern] again and again. */
class WallPlan(private val pattern: List<Hanging>) {
    private val length = pattern.sumOf { it.width + GAP }
    private val pictures = pattern.sumOf { it.pictures }

    fun hanging(place: Int): Hanging = pattern[place.mod(pattern.size)]

    /** Where the left side of a place is, from that of the first one. */
    fun start(place: Int): Int =
        place.floorDiv(pattern.size) * length + pattern.take(place.mod(pattern.size)).sumOf { it.width + GAP }

    /** The number of the first picture of a place. */
    fun picture(place: Int): Int =
        place.floorDiv(pattern.size) * pictures + pattern.take(place.mod(pattern.size)).sumOf { it.pictures }

    companion object {
        const val GAP = 42

        /** There is a [Hanging.Medium], under which the clock is, in every part as wide as a phone. */
        val Side = WallPlan(
            listOf(Hanging.Medium, Hanging.Large, Hanging.Pair, Hanging.Medium, Hanging.MediumLow, Hanging.Large),
        )

        /** The two rails of an upright screen. */
        val Upper = WallPlan(listOf(Hanging.Large, Hanging.Pair, Hanging.Large, Hanging.MediumLow))
        val Lower = WallPlan(listOf(Hanging.Medium, Hanging.Small))

        /** Where the picture that the wall rests on starts, on a screen [width] wide. */
        fun margin(width: Float): Float = (width - 746).coerceIn(48f, 142f)
    }
}

/** By how much everything is moved each [minute], so that nothing marks the screen. Goes round in steps of 1 or 2. */
fun drift(minute: Long): Pair<Int, Int> {
    // Different lengths, so that it is long before the same place comes back.
    fun swing(length: Int): Int {
        val step = minute.mod(length * 4)
        return if (step <= length * 2) step - length else length * 3 - step
    }
    return swing(6) to swing(5)
}
