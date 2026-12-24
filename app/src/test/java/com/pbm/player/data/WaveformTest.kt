package com.pbm.player.data

import android.media.AudioFormat
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WaveformTest {
    private val folder = File(RuntimeEnvironment.getApplication().cacheDir, "waveforms-test")
    private val song = Uri.parse("content://docs/song")
    private val ramp = Waveform(FloatArray(WaveformReader.LEVELS) { it / (WaveformReader.LEVELS - 1f) })

    @Before
    fun emptyFolder() {
        folder.deleteRecursively()
    }

    @Test
    fun loudPartsAreTallAndMissingOnesTakeTheirNeighborsLevel() {
        val levels = WaveformLevels(count = 10, durationUs = 10_000_000)
        for (second in listOf(0, 1, 2, 3, 5, 6, 7, 8)) {
            levels.add(second * 1_000_000L + 1, if (second < 4) 0.1f else 0.4f)
            levels.add(second * 1_000_000L + 500_000, if (second < 4) 0.1f else 0.4f)
        }
        val waveform = checkNotNull(levels.build())
        assertEquals(1f, waveform.at(0.6f), 0.001f)
        assertTrue("the quiet part stays visible but low: ${waveform.at(0.1f)}", waveform.at(0.1f) in 0.05f..0.3f)
        assertEquals("second 4 was never heard", waveform.levels[3], waveform.levels[4], 0f)
        assertEquals("neither was 9", waveform.levels[8], waveform.levels[9], 0f)
    }

    @Test
    fun aSongThatCouldBarelyBeReadHasNoWaveformAndASilentOneIsFlat() {
        val barely = WaveformLevels(10, 10_000_000)
        repeat(4) { barely.add(it * 1_000_000L, 0.5f) }
        assertNull(barely.build())

        val silent = WaveformLevels(10, 10_000_000)
        repeat(10) { silent.add(it * 1_000_000L, 0f) }
        assertTrue(checkNotNull(silent.build()).levels.all { it == 0f })
    }

    /** The same half-loud tone measures the same in every format a decoder may answer in. */
    @Test
    fun loudnessIsTheSameInEverySampleFormat() {
        val tone = FloatArray(4_800) { (0.5 * sin(2 * PI * 440 * it / 48_000)).toFloat() }
        fun buffer(bytes: Int, write: ByteBuffer.(Float) -> Unit): ByteBuffer =
            ByteBuffer.allocate(tone.size * bytes).order(ByteOrder.nativeOrder()).apply { tone.forEach { write(it) }; flip() }

        val expected = 0.5f / kotlin.math.sqrt(2f)
        assertEquals(expected, loudness(buffer(2) { putShort((it * 32767).toInt().toShort()) }, AudioFormat.ENCODING_PCM_16BIT), 0.01f)
        assertEquals(expected, loudness(buffer(4) { putFloat(it) }, AudioFormat.ENCODING_PCM_FLOAT), 0.01f)
        assertEquals(expected, loudness(buffer(4) { putInt((it * Int.MAX_VALUE).toInt()) }, AudioFormat.ENCODING_PCM_32BIT), 0.01f)
        assertEquals(
            expected,
            loudness(buffer(3) { v -> val i = (v * 8_388_607).toInt(); put(i.toByte()); put((i shr 8).toByte()); put((i shr 16).toByte()) }, AudioFormat.ENCODING_PCM_24BIT_PACKED),
            0.01f,
        )
        assertEquals(expected, loudness(buffer(1) { put((it * 127 + 128).toInt().toByte()) }, AudioFormat.ENCODING_PCM_8BIT), 0.01f)
        assertEquals("nothing to measure", -1f, loudness(ByteBuffer.allocate(0), AudioFormat.ENCODING_PCM_16BIT), 0f)
    }

    @Test
    fun aWaveformIsDecodedOnceAndKeptAcrossRestarts() = runBlocking {
        var decoded = 0
        fun reader() = WaveformReader(folder) { _, _ -> decoded++; ramp }
        val first = reader()
        assertNull(first.cached(song, 200_000))
        assertNotNull(first.read(song, 200_000))
        assertNotNull("known at once the next time", first.cached(song, 200_000))
        first.read(song, 200_000)
        assertEquals(1, decoded)

        val restored = checkNotNull(reader().read(song, 200_000))
        assertEquals("read from the disk", 1, decoded)
        for (at in listOf(0f, 0.3f, 1f)) assertEquals(ramp.at(at), restored.at(at), 0.01f)

        reader().read(song, 180_000)
        assertEquals("another song in the same place", 2, decoded)
    }

    @Test
    fun aDamagedFileIsReadAgain() = runBlocking {
        WaveformReader(folder) { _, _ -> ramp }.read(song, 200_000)
        checkNotNull(folder.listFiles()).single().writeBytes(ByteArray(3))
        var decoded = 0
        val reader = WaveformReader(folder) { _, _ -> decoded++; ramp }
        assertNotNull(reader.read(song, 200_000))
        assertEquals(1, decoded)
        assertNull("a song of unknown length has no waveform", reader.read(song, 0))
    }

    /** Trying can take many seconds, and the player asks every time it opens. */
    @Test
    fun aSongThatCannotBeReadIsNotTriedAgainUntilARestart() = runBlocking {
        var decoded = 0
        fun reader() = WaveformReader(folder) { _, _ -> decoded++; null }
        val reader = reader()
        repeat(3) { assertNull(reader.read(song, 200_000)) }
        assertEquals(1, decoded)
        reader().read(song, 200_000)
        assertEquals(2, decoded)
    }

    /**
     * Android's MP3 decoder ignores the times it is given after the first and counts samples
     * instead. Listening in at places all over a song, every sound still has to land in its place.
     */
    @Test
    fun soundsLandInTheirPlaceWhetherOrNotADecoderCountsTimeItself() {
        val durationUs = 240_000_000L
        for (frameUs in listOf(26_122L, 23_220L, 92_880L, 20_000L, 2_900L)) for (counts in listOf(false, true)) {
            val levels = WaveformLevels(WaveformReader.LEVELS, durationUs)
            val moments = Moments()
            var countedUs = 0L
            var frames = 0
            repeat(2 * WaveformReader.LEVELS) { probe ->
                var at = ((probe + 0.5) / (2 * WaveformReader.LEVELS) * durationUs).toLong() / frameUs * frameUs
                assertTrue(moments.isOver)
                moments.begin()
                var first = true
                while (!moments.isOver) {
                    val told = moments.feed(at, frameUs)
                    // The song gets steadily louder, but a frame right after a jump comes out silent.
                    val loudness = if (first) 0f else at.toFloat() / durationUs
                    moments.placeOf(if (counts) countedUs else told)?.let { levels.add(it, loudness) }
                    countedUs += frameUs
                    at += frameUs
                    first = false
                    frames++
                }
            }
            val waveform = checkNotNull(levels.build()) { "$frameUs us frames, counting: $counts" }
            for (i in 1 until WaveformReader.LEVELS) {
                val rise = waveform.levels[i] - waveform.levels[i - 1]
                assertTrue("$frameUs us frames, counting: $counts, level $i: $rise", rise in 0f..0.02f)
            }
            assertEquals(0f, waveform.levels.first(), 0.01f)
            assertTrue("only a few seconds are decoded: $frames frames", frames * frameUs < 65_000_000)
        }
    }

    @Test
    fun theFolderDoesNotGrowForever() = runBlocking {
        val reader = WaveformReader(folder) { _, _ -> ramp }
        repeat(WaveformReader.KEPT_FILES + 20) { reader.read(Uri.parse("content://docs/$it"), 200_000) }
        assertTrue(checkNotNull(folder.listFiles()).size <= WaveformReader.KEPT_FILES)
    }

    @Test
    fun anUnreadableSongGivesNoWaveform() = runBlocking {
        assertNull(WaveformDecoder(RuntimeEnvironment.getApplication()).decode(Uri.parse("content://nobody/home"), 200_000))
    }
}
