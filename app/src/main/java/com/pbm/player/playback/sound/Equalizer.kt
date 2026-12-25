package com.pbm.player.playback.sound

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

/** The equalizer's switch and how far each of [BANDS_HZ] is turned up or down, in decibels. */
data class EqualizerSettings(
    val enabled: Boolean = false,
    val gainsDb: List<Float> = FLAT,
) {
    /** Whether it would change nothing. */
    val isFlat: Boolean get() = !enabled || gainsDb.all { it == 0f }

    companion object {
        /** The middle of each band, an octave apart. */
        val BANDS_HZ = listOf(31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)
        const val MAX_GAIN_DB = 12f
        val FLAT: List<Float> = List(BANDS_HZ.size) { 0f }
    }
}

/** Ready-made [EqualizerSettings.gainsDb]. */
enum class EqualizerPreset(vararg gains: Int) {
    Flat(0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
    BassBoost(6, 5, 4, 2, 0, 0, 0, 0, 0, 0),
    BassReducer(-6, -5, -4, -2, 0, 0, 0, 0, 0, 0),
    TrebleBoost(0, 0, 0, 0, 0, 1, 2, 4, 5, 6),
    TrebleReducer(0, 0, 0, 0, 0, -1, -2, -4, -5, -6),
    Vocal(-3, -2, -1, 1, 3, 4, 4, 2, 0, -1),
    Rock(5, 4, 2, 0, -1, -1, 1, 3, 4, 4),
    Pop(-1, 0, 2, 3, 4, 3, 1, 0, -1, -1),
    Jazz(3, 2, 1, 2, -1, -1, 0, 1, 2, 3),
    Classical(4, 3, 2, 1, -1, -1, 0, 2, 3, 4),
    Electronic(5, 4, 1, 0, -2, 1, 0, 1, 4, 5),
    Loudness(6, 4, 0, 0, -2, 0, -1, -4, 4, 1),
    ;

    val gainsDb: List<Float> = gains.map { it.toFloat() }
}

/**
 * Ten peaking filters in a row (the "Audio EQ Cookbook" by Robert Bristow-Johnson), one per band.
 *
 * What is turned up could get louder than the loudest value there is, and would crackle. So the
 * whole sound is made quieter by as much as the strongest boost ([headroom]).
 */
internal class EqualizerFilter(gainsDb: List<Float>, private val sampleRate: Int, private val channels: Int) {
    private val bands = EqualizerSettings.BANDS_HZ.zip(gainsDb)
        // Nothing to do, or above what this sample rate can hold.
        .filter { (hz, gain) -> gain != 0f && hz < sampleRate * 0.45 }
        .map { (hz, gain) -> Peak(hz.toDouble(), gain.toDouble(), sampleRate.toDouble()) }

    /** Per band and channel, the two values a filter remembers. */
    private val memory = DoubleArray(bands.size * channels * 2)

    /** What the sound is multiplied with, so that nothing gets louder than before. */
    val headroom: Float = 10f.pow(-maxOf(0f, loudestDb()) / 20f)

    /** Whether it was made for sound of this kind. */
    fun fits(sampleRate: Int, channels: Int) = sampleRate == this.sampleRate && channels == this.channels

    fun process(sample: Float, channel: Int): Float {
        var value = sample.toDouble() * headroom
        var at = channel * 2
        for (band in bands) {
            val out = band.b0 * value + memory[at]
            memory[at] = band.b1 * value - band.a1 * out + memory[at + 1]
            memory[at + 1] = band.b2 * value - band.a2 * out
            value = out
            at += channels * 2
        }
        return value.toFloat()
    }

    /** How much louder (or quieter) a tone of [hz] gets, in decibels, before [headroom]. */
    fun gainDbAt(hz: Double): Float = bands.sumOf { it.gainDbAt(hz, sampleRate.toDouble()) }.toFloat()

    private fun loudestDb(): Float =
        if (bands.isEmpty()) 0f else (0..CHECKED_TONES).maxOf { gainDbAt(20.0 * 1_000.0.pow(it / CHECKED_TONES.toDouble())) }

    private class Peak(hz: Double, gainDb: Double, sampleRate: Double) {
        val b0: Double
        val b1: Double
        val b2: Double
        val a1: Double
        val a2: Double

        init {
            val amplitude = 10.0.pow(gainDb / 40.0)
            val angle = 2 * PI * hz / sampleRate
            val alpha = sin(angle) / (2 * WIDTH_Q)
            val a0 = 1 + alpha / amplitude
            b0 = (1 + alpha * amplitude) / a0
            b1 = -2 * cos(angle) / a0
            b2 = (1 - alpha * amplitude) / a0
            a1 = b1
            a2 = (1 - alpha / amplitude) / a0
        }

        fun gainDbAt(hz: Double, sampleRate: Double): Double {
            val angle = 2 * PI * minOf(hz, sampleRate / 2) / sampleRate
            fun size(c0: Double, c1: Double, c2: Double) = hypot(
                c0 + c1 * cos(angle) + c2 * cos(2 * angle),
                c1 * sin(angle) + c2 * sin(2 * angle),
            )
            return 20 * log10(size(b0, b1, b2) / size(1.0, a1, a2))
        }
    }

    private companion object {
        /** Makes each band an octave wide. */
        const val WIDTH_Q = 1.41
        const val CHECKED_TONES = 120
    }
}
