package io.github.sbxdev3d.cimaise.data

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.tan

/** The level that ReplayGain brings tracks to, in LUFS. */
private const val TARGET_LUFS = -18f

/** Quieter parts are silence, and quieter by this much than the rest, pauses. Neither counts. */
private const val SILENCE_LUFS = -70.0
private const val PAUSE_LU = 10.0

/**
 * How loud a track sounds as a whole, as broadcasters measure it (ITU-R BS.1770): what the ear hears best counts
 * more, and pauses do not count.
 */
class LoudnessMeter(sampleRate: Int, private val channels: Int) {

    private val filters = Array(channels) { EarFilter(sampleRate) }
    private val weights = FloatArray(channels) { channel ->
        when {
            // The phone plays a single channel on both sides.
            channels == 1 -> 2f
            // Of five loudspeakers and one for the bass, which does not count, the last two are behind.
            channels >= 6 && channel == 3 -> 0f
            channels >= 6 && channel >= 4 -> 1.41f
            else -> 1f
        }
    }

    /** The energy of each tenth of a second. */
    private val tenths = ArrayList<Double>()
    private val tenth = sampleRate / 10
    private var energy = 0.0
    private var moments = 0
    private var channel = 0

    /** The highest sample, where 1 is the most that a file can normally hold. */
    var peak = 0f
        private set

    /** Channel after channel, for each moment. */
    fun add(sample: Float) {
        if (abs(sample) > peak) peak = abs(sample)
        val heard = filters[channel].process(sample.toDouble())
        energy += weights[channel] * heard * heard
        if (++channel < channels) return
        channel = 0
        if (++moments < tenth) return
        tenths += energy / tenth
        energy = 0.0
        moments = 0
    }

    /** In LUFS, or null when there is only silence. */
    fun loudness(): Float? {
        // Moments of 0.4 seconds, which overlap.
        val blocks = tenths.windowed(4) { it.sum() / 4 }.filter { lufs(it) > SILENCE_LUFS }
        if (blocks.isEmpty()) return null
        val limit = lufs(blocks.average()) - PAUSE_LU
        return lufs(blocks.filter { lufs(it) > limit }.average()).toFloat()
    }

    private fun lufs(energy: Double) = -0.691 + 10 * log10(energy)
}

/** Lifts the treble as the head does, then takes out the lowest bass. The numbers are those of the standard. */
private class EarFilter(sampleRate: Int) {
    private val head: Biquad
    private val bass: Biquad

    init {
        val k = tan(PI * 1681.974450955533 / sampleRate)
        val q = 0.7071752369554196
        val high = 10.0.pow(3.999843853973347 / 20)
        val middle = high.pow(0.4996667741545416)
        val a0 = 1 + k / q + k * k
        head = Biquad(
            (high + middle * k / q + k * k) / a0,
            2 * (k * k - high) / a0,
            (high - middle * k / q + k * k) / a0,
            2 * (k * k - 1) / a0,
            (1 - k / q + k * k) / a0,
        )
    }

    init {
        val k = tan(PI * 38.13547087602444 / sampleRate)
        val q = 0.5003270373238773
        val a0 = 1 + k / q + k * k
        bass = Biquad(1.0, -2.0, 1.0, 2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0)
    }

    fun process(sample: Double) = bass.process(head.process(sample))
}

private class Biquad(
    private val b0: Double,
    private val b1: Double,
    private val b2: Double,
    private val a1: Double,
    private val a2: Double,
) {
    private var z1 = 0.0
    private var z2 = 0.0

    fun process(x: Double): Double {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }
}

/** How much to multiply a track by, from what was measured. */
fun measuredGain(lufs: Float, peak: Float): Float = safeGain(TARGET_LUFS - lufs, peak)
