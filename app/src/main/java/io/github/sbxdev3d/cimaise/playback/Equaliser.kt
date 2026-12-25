package io.github.sbxdev3d.cimaise.playback

import io.github.sbxdev3d.cimaise.data.EQ_BANDS
import io.github.sbxdev3d.cimaise.data.decibels
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** Two octaves lie between the bands, so their curves meet. */
private const val Q = 0.8

/** Raises or lowers five parts of the sound. The whole is turned down by as much as the highest is raised. */
class Equaliser(gains: List<Int>, sampleRate: Int, private val channels: Int) {

    private val bands = EQ_BANDS.zip(gains)
        // A sound sampled at 22 kHz holds nothing above 11 kHz.
        .filter { (hertz, db) -> db != 0 && hertz < sampleRate * 0.45 }
        .map { (hertz, db) -> Peak(hertz, db, sampleRate, channels) }
        .toTypedArray()
    private val room = decibels(-(gains.maxOrNull() ?: 0).coerceAtLeast(0).toFloat())

    fun process(sample: Float, channel: Int): Float {
        var x = (sample * room).toDouble()
        for (band in bands) x = band.process(x, channel)
        return x.toFloat()
    }

    /** The "peaking" filter of the Audio EQ Cookbook. */
    private class Peak(hertz: Int, db: Int, sampleRate: Int, channels: Int) {
        private val a = 10.0.pow(db / 40.0)
        private val w = 2 * PI * hertz / sampleRate
        private val alpha = sin(w) / (2 * Q)
        private val a0 = 1 + alpha / a
        private val b0 = (1 + alpha * a) / a0
        private val b1 = -2 * cos(w) / a0
        private val b2 = (1 - alpha * a) / a0
        private val a2 = (1 - alpha / a) / a0
        private val z1 = DoubleArray(channels)
        private val z2 = DoubleArray(channels)

        fun process(x: Double, channel: Int): Double {
            val y = b0 * x + z1[channel]
            z1[channel] = b1 * x - b1 * y + z2[channel]
            z2[channel] = b2 * x - a2 * y
            return y
        }
    }
}
