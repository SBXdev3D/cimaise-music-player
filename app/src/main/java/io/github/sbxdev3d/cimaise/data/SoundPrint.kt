package io.github.sbxdev3d.cimaise.data

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** How many numbers describe the colour of the sound. */
internal const val TONES = 12

/** They come first, with how each varies with the others. The rest tells of the rhythm, the energy and the harmony. */
internal const val TONE_SIZE = TONES + TONES * (TONES + 1) / 2

private const val GROUPS = 4
private const val PARTS = 6
private const val TEMPI = 30

/** The sizes of what follows the tones: attacks and energy, pulse, tempo, harmony. */
internal val REST_SIZES = listOf(2 * GROUPS + 2, PARTS * PARTS, TEMPI, 3)
internal val PRINT_SIZE = TONE_SIZE + REST_SIZES.sum()

/** Most of music is under half of this, in samples each second. */
private const val RATE = 22_050

/** About 46 milliseconds, for the tone and the rhythm. */
private const val SHORT = 1024
private const val STEP = SHORT / 2

/** Long enough to tell one note from the next. */
private const val LONG = 8192
private const val BANDS = 36

/** Six seconds, in steps. */
private const val PULSE = 128
private const val MIN_SECONDS = 15

private val GROUP_EDGES = intArrayOf(0, 6, 14, 24, 36)
private val PART_EDGES = intArrayOf(0, 4, 8, 13, 19, 27, 36)

/** How many times each second something comes back. */
private val PULSE_EDGES = doubleArrayOf(0.3, 0.9, 1.6, 2.6, 4.2, 7.0, 12.0)

/** What hears the sound of a file, channel after channel for each moment, from -1 to 1. */
interface SoundListener {
    fun add(sample: Float)
}

/**
 * Describes how a piece of music sounds in [PRINT_SIZE] numbers: its colour, its rhythm and tempo, its energy and its
 * harmony. Two of them are compared by [Likeness]. They do not depend on how loud the file is.
 */
class SoundPrinter(sampleRate: Int, private val channels: Int) : SoundListener {

    /** Only one sample out of these is kept, once what it cannot hold is filtered out. */
    private val keepOne = max(1, (sampleRate / RATE.toFloat()).roundToInt())
    private val rate = sampleRate / keepOne.toDouble()
    private val filter = lowPass(keepOne)

    /** Everything is in there twice, so that the last samples always follow each other. */
    private val recent = FloatArray(2 * filter.size)
    private var at = 0
    private var skipped = 0
    private var channel = 0
    private var moment = 0f

    private var sound = FloatArray(RATE * 60)
    private var size = 0

    override fun add(sample: Float) {
        moment += sample
        if (++channel < channels) return
        recent[at] = moment / channels
        recent[at + filter.size] = recent[at]
        if (++at == filter.size) at = 0
        channel = 0
        moment = 0f
        if (++skipped < keepOne) return
        skipped = 0
        var kept = 0f
        for (i in filter.indices) kept += filter[i] * recent[at + i]
        if (size == sound.size) sound = sound.copyOf(size * 3 / 2)
        sound[size++] = kept
    }

    /** Null when there is too little to hear. */
    fun print(): FloatArray? {
        if (size < rate * MIN_SECONDS) return null
        var energy = 0.0
        for (i in 0 until size) energy += sound[i] * sound[i]
        val level = sqrt(energy / size)
        if (level < 1e-5) return null
        for (i in 0 until size) sound[i] = (sound[i] / level).toFloat()

        val bands = bands()
        val print = FloatArray(PRINT_SIZE)
        tones(bands).copyInto(print)
        var place = TONE_SIZE
        for (part in listOf(attacks(bands), energies(), pulses(bands), tempi(bands), harmony())) {
            part.copyInto(print, place)
            place += part.size
        }
        return print.takeIf { all -> all.all { it.isFinite() } }
    }

    /** The strength of each band of pitches, in decibels, at each step. */
    private fun bands(): Array<FloatArray> {
        fun mel(hz: Double) = 2595 * log10(1 + hz / 700)
        fun hz(mel: Double) = 700 * (10.0.pow(mel / 2595) - 1)
        val edges = DoubleArray(BANDS + 2) { hz(mel(40.0) + (mel(8000.0) - mel(40.0)) * it / (BANDS + 1)) }
        val fourier = Fourier(SHORT)
        // A triangle over each band.
        val weights = Array(BANDS) { band ->
            FloatArray(SHORT / 2 + 1) { bin ->
                val f = bin * rate / SHORT
                min((f - edges[band]) / (edges[band + 1] - edges[band]), (edges[band + 2] - f) / (edges[band + 2] - edges[band + 1]))
                    .coerceAtLeast(0.0).toFloat()
            }
        }
        val ranges = weights.map { w -> w.indexOfFirst { it > 0 }..w.indexOfLast { it > 0 } }
        return Array((size - SHORT) / STEP + 1) { step ->
            val power = fourier.power(sound, step * STEP)
            FloatArray(BANDS) { band ->
                var sum = 0.0
                // Empty for a band narrower than what is measured.
                if (ranges[band].first >= 0) for (bin in ranges[band]) sum += weights[band][bin] * power[bin]
                (10 * log10(sum / SHORT + 1e-3)).toFloat()
            }
        }
    }

    private fun tones(bands: Array<FloatArray>): FloatArray {
        val waves = Array(TONES) { tone ->
            FloatArray(BANDS) { (sqrt(2.0 / BANDS) * cos(PI * (tone + 1) * (it + 0.5) / BANDS)).toFloat() }
        }
        val tones = Array(bands.size) { step -> FloatArray(TONES) { tone -> dot(waves[tone], bands[step]) } }
        val result = FloatArray(TONE_SIZE)
        for (tone in 0 until TONES) result[tone] = mean(tones.size) { tones[it][tone] }
        var place = TONES
        for (a in 0 until TONES) for (b in 0..a) {
            var sum = 0.0
            for (step in tones) sum += (step[a] - result[a]).toDouble() * (step[b] - result[b])
            result[place++] = (sum / (tones.size - 1)).toFloat()
        }
        return result
    }

    /** How strongly the sound rises at each step, for low to high pitches. */
    private fun rises(bands: Array<FloatArray>) = Array(GROUPS) { group ->
        val range = GROUP_EDGES[group] until GROUP_EDGES[group + 1]
        FloatArray(bands.size - 1) { step ->
            var sum = 0f
            for (band in range) sum += max(0f, bands[step + 1][band] - bands[step][band])
            sum / range.count()
        }
    }

    private fun attacks(bands: Array<FloatArray>): FloatArray {
        val rises = rises(bands)
        return FloatArray(2 * GROUPS) { if (it < GROUPS) rises[it].mean() else rises[it - GROUPS].deviation() }
    }

    /** How much the music goes from soft to loud. */
    private fun energies(): FloatArray {
        val levels = FloatArray(size / STEP) { step ->
            (10 * log10(mean(STEP) { sound[step * STEP + it].let { s -> s * s } } + 1e-3)).toFloat()
        }
        val sorted = levels.sortedArray()
        return floatArrayOf(levels.deviation(), sorted.part(0.95) - sorted.part(0.10))
    }

    /** How much the sound swells, slowly to quickly, for low to high pitches. */
    private fun pulses(bands: Array<FloatArray>): FloatArray {
        val fourier = Fourier(PULSE)
        val starts = 0..bands.size - PULSE step PULSE / 2
        return FloatArray(PARTS * PARTS).also { result ->
            for (part in 0 until PARTS) {
                val range = PART_EDGES[part] until PART_EDGES[part + 1]
                val level = FloatArray(bands.size) { step -> mean(range.count()) { bands[step][range.first + it] } }
                val windows = starts.map { start ->
                    val window = level.copyOfRange(start, start + PULSE)
                    val middle = window.mean()
                    for (i in window.indices) window[i] -= middle
                    fourier.power(window, 0).map { sqrt(it) / PULSE }
                }
                for (speed in 0 until PARTS) {
                    val bins = (0..PULSE / 2).filter {
                        it * rate / STEP / PULSE in PULSE_EDGES[speed]..<PULSE_EDGES[speed + 1]
                    }
                    val usual = mean(bins.size) { bin -> windows.map { it[bins[bin]] }.toFloatArray().sortedArray().part(0.5) }
                    result[part * PARTS + speed] = ln(usual + 1e-3f)
                }
            }
        }
    }

    /** How regularly the sound rises, from 40 to 240 times each minute. */
    private fun tempi(bands: Array<FloatArray>): FloatArray {
        val result = FloatArray(TEMPI)
        for (rises in rises(bands)) {
            val middle = rises.mean()
            val even = FloatArray(rises.size) { rises[it] - middle }
            fun alike(lag: Int) = mean(even.size - lag) { even[it] * even[it + lag] }
            val lags = FloatArray((rate / STEP * 60 / 40).toInt() + 2, ::alike)
            for (tempo in 0 until TEMPI) {
                val lag = rate / STEP * 60 / (40 * 6.0.pow(tempo / (TEMPI - 1.0)))
                val whole = lag.toInt()
                val between = (lag - whole).toFloat()
                result[tempo] += (lags[whole] * (1 - between) + lags[whole + 1] * between) / (lags[0] + 1e-9f) / GROUPS
            }
        }
        return result
    }

    /** Whether few notes sound at once, and how much they change. */
    private fun harmony(): FloatArray {
        val fourier = Fourier(LONG)
        val notes = IntArray(LONG / 2 + 1) { bin ->
            val f = bin * rate / LONG
            // The same note in every octave.
            if (f > 80 && f < 2000) (12 * ln(f / 440) / ln(2.0)).roundToInt().mod(12) else -1
        }
        val counts = IntArray(12) { note -> notes.count { it == note } }
        val steps = Array((size - LONG) / (LONG / 2) + 1) { step ->
            val power = fourier.power(sound, step * LONG / 2)
            val strength = FloatArray(12)
            for (bin in notes.indices) if (notes[bin] >= 0) strength[notes[bin]] += sqrt(power[bin])
            for (note in 0 until 12) strength[note] /= counts[note]
            val all = strength.sum() + 1e-9f
            for (note in 0 until 12) strength[note] /= all
            strength
        }
        return floatArrayOf(
            mean(steps.size) { steps[it].max() },
            mean(12) { note -> FloatArray(steps.size) { steps[it][note] }.deviation() },
            mean(steps.size - 1) { step -> (0 until 12).sumOf { abs(steps[step + 1][it] - steps[step][it]).toDouble() }.toFloat() },
        )
    }
}

/** Lets through what one sample out of [keepOne] can hold. */
private fun lowPass(keepOne: Int): FloatArray {
    if (keepOne == 1) return floatArrayOf(1f)
    val half = 8 * keepOne
    val cut = 0.45 / keepOne
    val filter = DoubleArray(2 * half + 1) {
        val x = (it - half).toDouble()
        val wave = if (x == 0.0) 2 * cut else sin(2 * PI * cut * x) / (PI * x)
        wave * (0.5 + 0.5 * cos(PI * x / (half + 1)))
    }
    val all = filter.sum()
    return FloatArray(filter.size) { (filter[it] / all).toFloat() }
}

/** Splits [size] samples, a power of two, into the waves that they are made of. */
internal class Fourier(private val size: Int) {
    private val window = FloatArray(size) { (0.5 - 0.5 * cos(2 * PI * it / (size - 1))).toFloat() }
    private val cosines = FloatArray(size / 2) { cos(2 * PI * it / size).toFloat() }
    private val sines = FloatArray(size / 2) { -sin(2 * PI * it / size).toFloat() }
    private val order = IntArray(size) { Integer.reverse(it) ushr (Integer.numberOfLeadingZeros(size) + 1) }
    private val real = FloatArray(size)
    private val imaginary = FloatArray(size)

    /** The strength of each wave in the samples from [start] on. */
    fun power(sound: FloatArray, start: Int): FloatArray {
        for (i in 0 until size) {
            real[order[i]] = sound[start + i] * window[i]
            imaginary[i] = 0f
        }
        var half = 1
        while (half < size) {
            val stride = size / (2 * half)
            for (first in 0 until size step 2 * half) for (k in 0 until half) {
                val c = cosines[k * stride]
                val s = sines[k * stride]
                val a = first + k
                val b = a + half
                val r = real[b] * c - imaginary[b] * s
                val i = real[b] * s + imaginary[b] * c
                real[b] = real[a] - r
                imaginary[b] = imaginary[a] - i
                real[a] += r
                imaginary[a] += i
            }
            half *= 2
        }
        return FloatArray(size / 2 + 1) { real[it] * real[it] + imaginary[it] * imaginary[it] }
    }
}

private inline fun mean(count: Int, value: (Int) -> Float): Float {
    var sum = 0.0
    for (i in 0 until count) sum += value(i)
    return if (count == 0) 0f else (sum / count).toFloat()
}

private fun FloatArray.mean(): Float = mean(size) { this[it] }

private fun FloatArray.deviation(): Float {
    val middle = mean()
    return sqrt(mean(size) { (this[it] - middle) * (this[it] - middle) })
}

/** The value under which a [part] of these are. They must be sorted. */
private fun FloatArray.part(part: Double): Float {
    val place = part * (size - 1)
    val whole = place.toInt()
    return this[whole] + (this[min(whole + 1, size - 1)] - this[whole]) * (place - whole).toFloat()
}

internal fun dot(a: FloatArray, b: FloatArray): Float {
    var sum = 0f
    for (i in a.indices) sum += a[i] * b[i]
    return sum
}
