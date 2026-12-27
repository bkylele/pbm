package com.pbm.player.playback.sound

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * Applies the volume leveling and the equalizer to the decoded sound. With both off, the sound
 * passes through unchanged, bit for bit; it always passes through, so that a change in the
 * settings is heard at once instead of from the next song on.
 *
 * Media3 converts everything to 16 bits before it gets here.
 */
@OptIn(UnstableApi::class)
internal class SoundProcessor(private val controls: SoundControls) : BaseAudioProcessor() {
    /** The ReplayGain of the songs that play next, by their place in the playlist. */
    private val gains = object : LinkedHashMap<Any, ReplayGain>() {
        override fun removeEldestEntry(eldest: Map.Entry<Any, ReplayGain>) = size > REMEMBERED_SONGS
    }
    private var replayGain = NO_GAIN

    /** The factor the last sample got. A change mid-song glides there, or it would click. */
    private var factor = 1f
    private var startsFresh = true

    /** The equalizer, null when it is off or changes nothing. */
    private var filter: EqualizerFilter? = null
    private var filterSettings: EqualizerSettings? = null

    /** What [filter] was before the settings changed, and how much of the way to it is left (1 to 0). */
    private var formerFilter: EqualizerFilter? = null
    private var formerShare = 0f

    /** Announces a song before its sound arrives. The gain changes exactly where the song starts. */
    fun expect(periodUid: Any, gain: ReplayGain?) {
        gains.remove(periodUid)
        gains[periodUid] = gain ?: NO_GAIN
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        val next = streamMetadata.periodUid?.let(gains::get) ?: NO_GAIN
        if (next != replayGain) startsFresh = true
        replayGain = next
        // A new sample rate needs new filters; the same one keeps them, so songs join smoothly.
        val current = filter
        if (current != null && !current.fits(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)) {
            filter = null
            filterSettings = null
        }
        // Nor can a filter that is still being blended out take another format.
        if (filterSettings == null || formerFilter?.fits(inputAudioFormat.sampleRate, inputAudioFormat.channelCount) == false) formerShare = 0f
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        val settings = controls.settings
        val target = replayGain.factor(settings.leveling)
        updateFilter(settings.equalizer)
        if (startsFresh) factor = target
        startsFresh = false

        val output = replaceOutputBuffer(bytes)
        val filter = filter
        if (filter == null && formerShare == 0f && factor == 1f && target == 1f) {
            output.put(inputBuffer)
        } else {
            val channels = inputAudioFormat.channelCount
            val frames = bytes / (2 * channels)
            val step = (target - factor) / frames
            val former = formerFilter
            val shareStep = 1f / (inputAudioFormat.sampleRate * BLEND_SECONDS)
            repeat(frames) {
                factor += step
                for (channel in 0 until channels) {
                    val original = inputBuffer.short * factor
                    var sample = if (filter != null) filter.process(original, channel) else original
                    if (formerShare > 0f) {
                        val before = if (former != null) former.process(original, channel) else original
                        sample += (before - sample) * formerShare
                    }
                    output.putShort(sample.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
                }
                formerShare = maxOf(0f, formerShare - shareStep)
            }
            factor = target
        }
        output.flip()
    }

    private fun updateFilter(settings: EqualizerSettings) {
        // One change at a time: while a slider moves, the next one follows when this one is done.
        if (settings == filterSettings || formerShare > 0f) return
        // A new filter starts out silent and may be louder or quieter. In the middle of a song,
        // switching to it at once would click.
        val isMidSong = filterSettings != null && !startsFresh
        formerFilter = filter
        formerShare = if (isMidSong) 1f else 0f
        filterSettings = settings
        filter = if (settings.isFlat) null else {
            EqualizerFilter(settings.gainsDb, inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        }
    }

    override fun onReset() {
        gains.clear()
        replayGain = NO_GAIN
        startsFresh = true
        filter = null
        filterSettings = null
        formerFilter = null
        formerShare = 0f
    }

    private companion object {
        val NO_GAIN = ReplayGain()

        /** How long a change of the equalizer takes. */
        const val BLEND_SECONDS = 0.05f

        /** The one that plays, the next one, and one to spare. */
        const val REMEMBERED_SONGS = 4
    }
}
