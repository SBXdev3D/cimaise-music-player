package io.github.sbxdev3d.cimaise.data

import kotlin.math.pow

/** The bands of the equaliser, in hertz. */
val EQ_BANDS = listOf(60, 230, 910, 3_600, 14_000)
const val EQ_MAX_DB = 12
val CROSSFADES = listOf(0, 2, 4, 8)
val SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/** Into how many smaller steps each step of the phone's volume can be cut. */
val VOLUME_CUTS = listOf(1, 2, 4, 8)

data class VolumeSettings(
    val cuts: Int = 4,
    /** Whether the phone's buttons have these steps when Cimaise is not on the screen. */
    val inBackground: Boolean = false,
) {
    fun checked() = copy(cuts = cuts.takeIf { it in VOLUME_CUTS } ?: 4)
}

data class SoundSettings(
    /** Whether tracks are brought to the same level, from what their files or a [LoudnessMeter] tell. */
    val sameVolume: Boolean = false,
    val crossfadeSeconds: Int = 0,
    /** In decibels, one for each of [EQ_BANDS]. */
    val equaliser: List<Int> = List(EQ_BANDS.size) { 0 },
) {
    val hasEqualiser: Boolean get() = equaliser.any { it != 0 }

    /** With only possible values, whatever a file holds. */
    fun checked() = copy(
        crossfadeSeconds = crossfadeSeconds.takeIf { it in CROSSFADES } ?: 0,
        equaliser = List(EQ_BANDS.size) { equaliser.getOrElse(it) { 0 }.coerceIn(-EQ_MAX_DB, EQ_MAX_DB) },
    )
}

fun decibels(db: Float): Float = 10f.pow(db / 20)

/** What [taggedGain] tells of a file, else what was [measured], else no change. */
fun replayGain(tags: List<Pair<String, String>>, measured: Float? = null): Float = taggedGain(tags) ?: measured ?: 1f

/**
 * How much to multiply the sound by, from the ReplayGain tags of a file: [tags] holds their names, in any
 * capitals, and values. Null without such tags.
 */
fun taggedGain(tags: List<Pair<String, String>>): Float? {
    val byName = tags.associate { (name, value) -> name.lowercase() to value.trim() }
    fun number(name: String) = byName[name]?.substringBefore(' ')?.removeSuffix("dB")?.replace(',', '.')?.toFloatOrNull()
    val db = number("replaygain_track_gain")
        // The one of Opus is in 256ths, and aims 5 dB lower.
        ?: number("r128_track_gain")?.let { it / 256 + 5 }
        ?: number("replaygain_album_gain")
        ?: return null
    return safeGain(db, number("replaygain_track_peak") ?: number("replaygain_album_peak"))
}

/** A track is only made louder when its highest sample, [peak], is known to have room for it. */
internal fun safeGain(db: Float, peak: Float?): Float {
    val loudest = if (peak != null && peak > 0) 1 / peak else 1f
    return decibels(db.coerceIn(-30f, 15f)).coerceAtMost(loudest.coerceAtLeast(1f))
}
