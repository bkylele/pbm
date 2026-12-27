package com.pbm.player.playback.sound

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
class SoundProcessorTest {
    private val controls = SoundControls()
    private val processor = SoundProcessor(controls)

    private fun startSong(uid: Any, gain: ReplayGain? = null, sampleRate: Int = 44_100, channels: Int = 1) {
        processor.expect(uid, gain)
        processor.configure(AudioProcessor.AudioFormat(sampleRate, channels, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata.Builder().setPeriodUid(uid).build())
    }

    private fun play(samples: List<Short>): List<Short> {
        val input = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach(input::putShort)
        input.flip()
        processor.queueInput(input)
        assertEquals(0, input.remaining())
        val output = processor.output
        return List(output.remaining() / 2) { output.short }
    }

    private fun tone(hz: Int, amplitude: Int, count: Int = 44_100) =
        List(count) { (amplitude * sin(2 * PI * hz * it / 44_100)).toInt().toShort() }

    /** How loud the settled part of a tone is. */
    private fun loudest(samples: List<Short>) = samples.drop(samples.size / 2).maxOf { abs(it.toInt()) }

    @Test
    fun withEverythingOffTheSoundIsUnchanged() {
        startSong("a", ReplayGain(songDb = -10f))
        val samples = List(5_000) { (it * 7919).toShort() }
        assertEquals(samples, play(samples))
    }

    @Test
    fun levelsEachSongByItsOwnGainFromItsFirstSample() {
        controls.settings = SoundSettings(leveling = VolumeLeveling.Song)
        startSong("quiet", ReplayGain(songDb = -20f))
        processor.expect("untagged", null)
        assertEquals(List(100) { 1_000.toShort() }, play(List(100) { 10_000 }))
        startSong("untagged")
        assertEquals(List(100) { 10_000.toShort() }, play(List(100) { 10_000 }))
    }

    @Test
    fun aChangeOfTheSettingsGlidesInsteadOfJumping() {
        startSong("a", ReplayGain(songDb = -20f))
        play(List(100) { 10_000 })
        controls.settings = SoundSettings(leveling = VolumeLeveling.Song)
        val heard = play(List(1_000) { 10_000 })
        assertTrue(heard.first() > 9_900)
        assertEquals(1_000, heard.last().toInt())
        assertTrue(heard.zipWithNext().all { (a, b) -> a - b in 0..15 })
        assertEquals(List(10) { 1_000.toShort() }, play(List(10) { 10_000 }))
    }

    @Test
    fun theEqualizerChangesItsBandAndLeavesOthers() {
        val gains = EqualizerSettings.FLAT.toMutableList().also { it[5] = -12f } // 1 kHz
        controls.settings = SoundSettings(equalizer = EqualizerSettings(enabled = true, gainsDb = gains))
        startSong("a")
        assertEquals(10_000 / 3.98, loudest(play(tone(1_000, 10_000))).toDouble(), 60.0)
        // Three octaves away it is within 0.2 dB.
        assertEquals(10_000.0, loudest(play(tone(125, 10_000))).toDouble(), 230.0)
        assertEquals(10_000.0, loudest(play(tone(8_000, 10_000))).toDouble(), 230.0)
    }

    @Test
    fun movingASliderOfTheEqualizerDoesNotClick() {
        fun bass(db: Float) = SoundSettings(equalizer = EqualizerSettings(true, listOf(db, db, db) + List(7) { 0f }))
        val samples = tone(100, 10_000, 44_100)
        fun largestStep(heard: List<Short>) = heard.zipWithNext().maxOf { (a, b) -> abs(b - a) }

        controls.settings = bass(0f)
        startSong("a")
        val steps = samples.chunked(1_000).mapIndexed { index, part ->
            // On, up and down in steps of 1 dB, and off in the end.
            controls.settings = if (index > 40) SoundSettings() else bass(12f - abs(index - 20) * 0.6f)
            play(part)
        }.flatten()
        assertEquals(samples.size, steps.size)
        // A 100 Hz tone this loud moves by 142 from one sample to the next, and is never louder than before.
        assertTrue("a step of ${largestStep(steps)}", largestStep(steps) <= 160)
        assertEquals("back to the original", samples.takeLast(100), steps.takeLast(100))
    }

    @Test
    fun turningEverythingUpNeverDistorts() {
        for (preset in EqualizerPreset.entries.map { it.gainsDb } + listOf(List(10) { 12f })) {
            val filter = EqualizerFilter(preset, 44_100, 1)
            for (hz in listOf(31, 62, 90, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)) {
                val gain = filter.gainDbAt(hz.toDouble()) + 20 * log10(filter.headroom)
                assertTrue("$preset at $hz Hz: $gain dB", gain <= 0.05f)
            }
        }
        controls.settings = SoundSettings(equalizer = EqualizerSettings(true, List(10) { 12f }))
        startSong("a")
        val heard = loudest(play(tone(250, 32_000)))
        assertTrue("$heard", heard in 20_000..32_100)
    }

    @Test
    fun bothEarsAreFilteredOnTheirOwn() {
        controls.settings = SoundSettings(equalizer = EqualizerSettings(true, EqualizerPreset.BassBoost.gainsDb))
        startSong("a", channels = 2)
        val left = tone(100, 8_000, 4_000)
        val heard = play(left.flatMap { listOf(it, 0) })
        assertTrue(heard.filterIndexed { index, _ -> index % 2 == 1 }.all { it.toInt() == 0 })
        assertTrue(heard.filterIndexed { index, _ -> index % 2 == 0 }.any { abs(it.toInt()) > 4_000 })
    }

    @Test
    fun songsWithTheSameFormatJoinWithoutAClickThroughTheEqualizer() {
        controls.settings = SoundSettings(equalizer = EqualizerSettings(true, EqualizerPreset.BassBoost.gainsDb))
        val samples = tone(80, 10_000, 20_000)
        startSong("a")
        val whole = play(samples)
        processor.reset()
        startSong("a")
        val first = play(samples.take(9_123))
        startSong("b")
        assertEquals(whole, first + play(samples.drop(9_123)))
    }

    @Test
    fun aSongOfAnotherFormatMayArriveWhileTheEqualizerIsStillBeingTurnedOff() {
        controls.settings = SoundSettings(equalizer = EqualizerSettings(true, EqualizerPreset.BassBoost.gainsDb))
        startSong("a")
        play(tone(100, 10_000, 1_000))
        controls.settings = SoundSettings()
        play(tone(100, 10_000, 100)) // A blend takes 2,205 samples.
        startSong("b", channels = 2)
        val samples = tone(100, 8_000, 4_000)
        assertEquals(samples, play(samples))
    }

    @Test
    fun aBandAboveWhatTheFileCanHoldIsSkipped() {
        controls.settings = SoundSettings(equalizer = EqualizerSettings(true, List(10) { -6f }))
        startSong("a", sampleRate = 8_000)
        val filter = EqualizerFilter(List(10) { -6f }, 8_000, 1)
        assertEquals("the highest tone in the file", 0f, filter.gainDbAt(4_000.0), 0.01f)
        assertEquals(9_000, loudest(play(List(8_000) { (if (it % 2 == 0) 9_000 else -9_000).toShort() })))
    }
}
