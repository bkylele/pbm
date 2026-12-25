package com.pbm.player.testing

import android.media.AudioDeviceInfo
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioOutputProvider.FormatConfig
import androidx.media3.exoplayer.audio.AudioOutputProvider.FormatSupport
import androidx.media3.exoplayer.audio.AudioOutputProvider.OutputConfig
import java.nio.ByteBuffer

/**
 * Stands in for the phone's sound hardware. Plays what it gets as Android's (simulated) clock
 * advances, and remembers what was heard, when, and how loud. Holds half a second of sound, like
 * a real one.
 */
@OptIn(UnstableApi::class)
internal class FakeSpeaker {
    /** Every sound output that was opened, in order. */
    val outputs = mutableListOf<Output>()

    /** How many outputs may be open at the same time. */
    @Volatile var maxOpen = Int.MAX_VALUE

    /** The next this many writes fail. */
    @Volatile var failingWrites = 0

    /** The next this many writes fail that happen only because a song's sound is complete. */
    @Volatile var failingLastWrites = 0

    /** Sound of this kind is refused, although the speaker said it could play it. */
    @Volatile var refusedSampleRate = 0

    /** Brings what was heard up to date with the clock. */
    @Synchronized
    fun update() = outputs.forEach { it.update() }

    /** A provider for one audio sink. All of them play here. */
    fun provider(): AudioOutputProvider = Provider()

    private inner class Provider : AudioOutputProvider {
        override fun getFormatSupport(formatConfig: FormatConfig): FormatSupport =
            if (Util.isEncodingLinearPcm(formatConfig.format.pcmEncoding)) {
                FormatSupport.Builder().setFormatSupportLevel(AudioOutputProvider.FORMAT_SUPPORTED_DIRECTLY).build()
            } else {
                FormatSupport.UNSUPPORTED
            }

        override fun getOutputConfig(formatConfig: FormatConfig): OutputConfig {
            if (formatConfig.format.sampleRate == refusedSampleRate) throw AudioOutputProvider.ConfigurationException("refused")
            return OutputConfig.Builder()
                .setEncoding(formatConfig.format.pcmEncoding)
                .setSampleRate(formatConfig.format.sampleRate)
                .setChannelMask(Util.getAudioTrackChannelConfig(formatConfig.format.channelCount))
                .setBufferSize(
                    formatConfig.format.sampleRate / 2 *
                        Util.getPcmFrameSize(formatConfig.format.pcmEncoding, formatConfig.format.channelCount),
                )
                .setAudioAttributes(formatConfig.audioAttributes)
                .setAudioSessionId(formatConfig.audioSessionId)
                .build()
        }

        override fun getAudioOutput(config: OutputConfig): AudioOutput = synchronized(this@FakeSpeaker) {
            if (outputs.count { it.isOpen } >= maxOpen) throw AudioOutputProvider.InitializationException()
            Output(config).also { outputs += it }
        }

        override fun addListener(listener: AudioOutputProvider.Listener) = Unit
        override fun removeListener(listener: AudioOutputProvider.Listener) = Unit
        override fun release() = Unit
    }

    /** What was heard of one output between two calls: [frames] frames from [from] on, all at [volume]. */
    class Moment(val atMs: Long, val from: Int, val frames: Int, val volume: Float)

    inner class Output(val config: OutputConfig) : AudioOutput {
        val channels = Integer.bitCount(config.channelMask)
        private val written = java.io.ByteArrayOutputStream()
        val moments = mutableListOf<Moment>()

        /** How much was heard. */
        val heardFrames: Int get() = moments.lastOrNull()?.let { it.from + it.frames } ?: 0
        val writtenFrames: Int get() = written.size() / (2 * channels)
        val firstHeardMs: Long get() = moments.first().atMs
        val lastHeardMs: Long get() = moments.last().let { it.atMs + it.frames * 1_000L / config.sampleRate }
        val sessionId: Int get() = config.audioSessionId

        var isOpen = true
            private set
        var isPlaying = false
            private set
        private var volumeNow = 1f
        private var playedMs = 0.0
        private var updatedMs = 0L
        private var isStopped = false
        private val listeners = mutableListOf<AudioOutput.Listener>()

        /** The samples that were heard. */
        fun heard(): List<Short> {
            val bytes = written.toByteArray()
            return List(heardFrames * channels) { ((bytes[2 * it + 1].toInt() shl 8) or (bytes[2 * it].toInt() and 0xff)).toShort() }
        }

        fun volumeAt(timeMs: Long): Float? = moments.lastOrNull { it.atMs <= timeMs && timeMs < it.atMs + it.frames * 1_000 / config.sampleRate }?.volume

        fun update() {
            val now = SystemClock.elapsedRealtime()
            if (isPlaying && now > updatedMs) {
                val from = heardFrames
                val until = minOf(((playedMs + now - updatedMs) * config.sampleRate / 1_000).toInt(), writtenFrames)
                if (until > from) moments += Moment(updatedMs, from, until - from, volumeNow)
                playedMs = until * 1_000.0 / config.sampleRate
            }
            updatedMs = now
        }

        private inline fun <T> locked(action: () -> T): T = synchronized(this@FakeSpeaker) {
            update()
            action()
        }

        // Like Android's: what was stopped plays its rest, and neither starts nor pauses any more.
        override fun play() = locked {
            if (!isStopped) isPlaying = true
            listeners.toList()
        }.forEach { it.onPositionAdvancing(System.currentTimeMillis()) }

        override fun pause() = locked { if (!isStopped) isPlaying = false }

        override fun write(buffer: ByteBuffer, encodedAccessUnitCount: Int, presentationTimeUs: Long): Boolean = locked {
            check(isOpen && !isStopped)
            val isLast = failingLastWrites > 0 && Throwable().stackTrace.any { it.methodName == "playToEndOfStream" }
            if (failingWrites > 0 || isLast) {
                if (isLast) failingLastWrites-- else failingWrites--
                throw AudioOutput.WriteException(/* errorCode = */ -6, /* isRecoverable = */ true)
            }
            val room = config.bufferSize - (writtenFrames - heardFrames) * 2 * channels
            val bytes = ByteArray(minOf(room, buffer.remaining()))
            buffer.get(bytes)
            written.write(bytes)
            !buffer.hasRemaining()
        }

        override fun stop() = locked { isStopped = true }
        override fun flush() = throw UnsupportedOperationException()
        override fun release() = locked {
            isOpen = false
            isPlaying = false
            listeners.toList()
        }.forEach { it.onReleased() }

        override fun setVolume(volume: Float) = locked { volumeNow = volume }
        override fun getPositionUs(): Long = locked { (playedMs * 1_000).toLong() }
        override fun getBufferSizeInFrames(): Long = config.bufferSize / (2L * channels)
        override fun getSampleRate(): Int = config.sampleRate
        override fun getAudioSessionId(): Int = config.audioSessionId
        override fun isOffloadedPlayback() = false
        override fun isStalled() = false
        override fun getPlaybackParameters(): PlaybackParameters = PlaybackParameters.DEFAULT
        override fun setPlaybackParameters(playbackParams: PlaybackParameters) = Unit
        override fun addListener(listener: AudioOutput.Listener) = locked { listeners += listener }
        override fun removeListener(listener: AudioOutput.Listener) = locked { listeners -= listener }
        override fun setOffloadDelayPadding(delayInFrames: Int, paddingInFrames: Int) = Unit
        override fun setOffloadEndOfStream() = Unit
        override fun attachAuxEffect(effectId: Int) = Unit
        override fun setAuxEffectSendLevel(level: Float) = Unit
        override fun setPreferredDevice(preferredDevice: AudioDeviceInfo?) = Unit
    }
}
