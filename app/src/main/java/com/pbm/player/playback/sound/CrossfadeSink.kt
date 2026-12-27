package com.pbm.player.playback.sound

import android.media.AudioDeviceInfo
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioSink
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Plays the decoded sound, and lets the end of one song overlap with the start of the next.
 *
 * ExoPlayer decodes one song after the other and hands the sound over here. There are two
 * [Voice]s, each able to play on its own. Normally only one is used and gets every call as it
 * comes, so songs follow one another without a gap. When [SoundControls.plan] asks for a
 * crossfade:
 *
 * 1. Near the end of a song, its remaining sound is taken over early and queued. ExoPlayer is then
 *    done with the song and starts to decode the next one.
 * 2. The next song's first sound goes to the other voice, which waits.
 * 3. When what is left of the first song is as long as the crossfade, the other voice starts and
 *    the volumes cross. From here on the next song's position is reported, so the player moves on
 *    to it: for ExoPlayer the first song has simply ended a little early.
 *
 * Everything runs on the playback thread, which calls in here every 10 ms.
 */
@OptIn(UnstableApi::class)
internal class CrossfadeSink(
    private val controls: SoundControls,
    createSink: (SoundProcessor) -> AudioSink,
) : AudioSink {
    private val voices = List(2) { SoundProcessor(controls).let { processor -> Voice(createSink(processor), processor) } }

    /** The voice whose position is reported: the one of the player's current song. */
    private var playing = voices[0]

    /** The next song's voice while it waits for the crossfade to begin. */
    private var incoming: Voice? = null

    /** The previous song's voice while it fades out. */
    private var outgoing: Voice? = null

    /** A song whose sound is about to arrive, until it is known which voice plays it. */
    private var arriving: Arrival? = null

    /** How long the crossfade that [incoming] waits for will be. */
    private var plannedFadeUs = 0L

    /** The running crossfade: where in the new song it began, and how long it is (0 = none). */
    private var fadeStartUs = 0L
    private var fadeUs = 0L

    private var isPlaying = false
    private var volume = 1f
    private var listener: AudioSink.Listener? = null

    /** How much more sound may be queued before the playback thread goes on with other things. */
    private var tickBudgetUs = 0L

    /** See [reported]. */
    private var aheadUs = 0L
    private var lastPositionUs = C.TIME_UNSET

    private var failure: AudioSink.WriteException? = null

    /** The voice that gets the sound ExoPlayer decodes now. */
    private val writer: Voice get() = incoming ?: playing

    private val other: Voice get() = if (playing === voices[0]) voices[1] else voices[0]

    private class Arrival {
        var offsetUs: Long? = null
        var discontinuity = false
        var config: AudioSink.AudioSinkConfig? = null
    }

    // The sound.

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        // Only called when another song begins.
        if (writer.hasSound) {
            arriving = Arrival().apply { offsetUs = outputStreamOffsetUs }
        } else {
            writer.setOffset(outputStreamOffsetUs)
        }
    }

    override fun handleDiscontinuity() {
        val arrival = arriving
        if (arrival != null) arrival.discontinuity = true else writer.handleDiscontinuity()
    }

    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        if (arriving == null && writer.hasSound && audioSinkConfig.uid != writer.uid) arriving = Arrival()
        val arrival = arriving ?: return writer.configure(audioSinkConfig)
        arrival.config = audioSinkConfig
        settleArrival()
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        throwFailure()
        work()
        if (arriving != null) {
            try {
                settleArrival()
            } catch (e: AudioSink.ConfigurationException) {
                throw e.asWriteException() // Not expected here by ExoPlayer.
            }
            if (arriving != null) return false
        }
        val voice = writer
        try {
            return voice.write(buffer, presentationTimeUs, encodedAccessUnitCount)
        } catch (e: AudioSink.InitializationException) {
            // The phone won't play two sounds at once. Then the song follows the other one.
            if (voice !== incoming || voice.isHeld) throw e
            incoming = null
            val config = checkNotNull(voice.config)
            playing.append(Arrival().apply { offsetUs = voice.offsetUs; discontinuity = true; this.config = config })
            voice.reset()
            return false
        }
    }

    /** Decides which voice plays the song that arrives, if that can be decided yet. */
    private fun settleArrival() {
        val arrival = arriving ?: return
        val config = arrival.config
        val plan = controls.plan
        if (config == null || plan == null) return appendArrival(arrival)
        // The song before it isn't even playing yet, so there can't be a plan for its end.
        if (incoming != null) return
        if (plan.fromUid == playing.uid) {
            if (plan.toUid == null) return appendArrival(arrival)
            if (plan.toUid == config.uid) {
                val fade = minOf(plan.fadeUs, (playing.endUs - playing.startUs) / 2)
                if (!playing.isPcm || !config.format.isPcm || fade < MIN_CROSSFADE_MS * 1_000) return appendArrival(arrival)
                if (outgoing != null) return // Never three songs at once.
                arriving = null
                plannedFadeUs = fade
                incoming = other.also {
                    it.append(arrival)
                    it.sink.setVolume(0f)
                }
                return
            }
        }
        // The plan is about to change, unless the song ends first.
        if (playing.remainingUs() < UNDECIDED_UNTIL_US) appendArrival(arrival)
    }

    /** Lets the song follow the last one without a crossfade. */
    private fun appendArrival(arrival: Arrival) {
        arriving = null
        writer.append(arrival)
    }

    override fun playToEndOfStream() {
        throwFailure()
        work()
        try {
            arriving?.let(::appendArrival)
        } catch (e: AudioSink.ConfigurationException) {
            throw e.asWriteException()
        }
        writer.finish()
        // One that still waits for its crossfade has to start before it can end.
        if (incoming == null) playing.pump()
    }

    /**
     * Whether the sound that has arrived can still be heard, although no more will come because
     * the decoder failed. A song that waits for its crossfade doesn't get to it any more: the one
     * before it plays to its end.
     */
    fun playsOnWithoutDecoder(): Boolean {
        arriving = null
        incoming?.reset()
        incoming = null
        playing.finish()
        work()
        return failure == null && !playing.isSilent
    }

    /** Passes on what went wrong while no sound was being handed over. */
    private fun throwFailure() {
        val e = failure ?: return
        failure = null
        throw e
    }

    // What has to happen all the time.

    /** Moves queued sound along, and starts, advances and ends crossfades. */
    private fun work() {
        playing.pumpOr { playing.recover(it) }
        outgoing?.let { voice -> voice.pumpOr { endOutgoing() } } // Only the rest of a song that is fading out.
        startCrossfadeIfDue()
        crossfade()
    }

    /** ExoPlayer expects exceptions only from some calls. From others they would end the app. */
    private inline fun Voice.pumpOr(onFailure: (AudioSink.WriteException) -> Unit) {
        try {
            pump()
        } catch (e: AudioSink.WriteException) {
            onFailure(e)
        } catch (e: AudioSink.InitializationException) {
            onFailure(AudioSink.WriteException(e.audioTrackState, e.format, e.isRecoverable).apply { initCause(e) })
        } catch (e: AudioSink.ConfigurationException) {
            onFailure(e.asWriteException())
        }
    }

    private fun startCrossfadeIfDue() {
        val next = incoming ?: return
        if (!next.isHeld) return
        // Nothing can follow in this voice any more, so its last bit of sound may be played.
        playing.finish()
        playing.pumpOr { playing.recover(it) }
        // A song with hardly any sound never fills the buffer. It starts at the latest when nothing else is heard.
        if (!next.isPrepared && !playing.isSilent) return
        val remainingUs = playing.remainingUs()
        if (remainingUs > plannedFadeUs) return
        outgoing = playing
        playing = next
        incoming = null
        aheadUs = 0
        lastPositionUs = C.TIME_UNSET
        if (remainingUs < SHORTEST_FADE_US) {
            // The song was over before the next one was ready. Fading that in would swallow its
            // first sound, because a new volume is heard earlier than the sound that is written.
            fadeUs = 0
            next.sink.setVolume(volume)
        } else {
            fadeStartUs = next.startUs
            fadeUs = remainingUs
        }
        crossfade()
        if (isPlaying) next.sink.play()
        listener?.onPositionDiscontinuity()
    }

    /** Sets the volumes so that both songs together stay equally loud. */
    private fun crossfade() {
        if (fadeUs == 0L) {
            if (outgoing?.isSilent == true) endOutgoing()
            return
        }
        val position = playing.sink.getCurrentPositionUs(false)
        val progress = if (position == AudioSink.CURRENT_POSITION_NOT_SET) 0f else {
            ((position - fadeStartUs) / fadeUs.toFloat()).coerceIn(0f, 1f)
        }
        if (progress >= 1f) {
            fadeUs = 0
            endOutgoing()
            playing.sink.setVolume(volume)
            return
        }
        val angle = progress * PI.toFloat() / 2
        playing.sink.setVolume(volume * sin(angle))
        outgoing?.let {
            it.sink.setVolume(volume * cos(angle))
            if (it.isSilent) endOutgoing()
        }
    }

    private fun endOutgoing() {
        outgoing?.reset()
        outgoing = null
    }

    // What ExoPlayer asks.

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        tickBudgetUs = TICK_BUDGET_US
        work()
        // Without its sound the song is over. Then the next one's sound tells ExoPlayer what happened.
        if (failure != null) return playing.endUs
        val position = playing.sink.getCurrentPositionUs(sourceEnded)
        return if (position == AudioSink.CURRENT_POSITION_NOT_SET) position else reported(position)
    }

    /**
     * The position to tell ExoPlayer, given the one that is heard.
     *
     * ExoPlayer begins to decode the next song only 10 seconds before the end of the current one,
     * which is too late for the longest crossfades. For those, the position slowly runs up to
     * 3.2 seconds ahead before the crossfade.
     */
    private fun reported(positionUs: Long): Long {
        val plan = controls.plan
        val passedUs = if (lastPositionUs == C.TIME_UNSET) 0 else (positionUs - lastPositionUs).coerceIn(0, 1_000_000)
        lastPositionUs = positionUs
        var wantedUs = 0L
        if (plan?.toUid != null && plan.fromUid == playing.uid) {
            val leftUs = playing.offsetUs + plan.durationUs - positionUs
            if (leftUs < plan.fadeUs + AHEAD_RAMP_US) wantedUs = (plan.fadeUs - MAX_FADE_WITHOUT_AHEAD_US).coerceAtLeast(0)
        }
        if (wantedUs == 0L && aheadUs == 0L) return positionUs
        val stepUs = passedUs / 4
        aheadUs = if (aheadUs < wantedUs) minOf(aheadUs + stepUs, wantedUs) else maxOf(aheadUs - stepUs, wantedUs)
        // The song must not seem to be over while it can still be heard. If the next one already
        // follows it in the same voice, it ends where that one begins.
        val endUs = when {
            positionUs < playing.offsetUs -> playing.offsetUs
            plan?.fromUid == playing.uid -> playing.offsetUs + (plan?.durationUs ?: 0)
            else -> Long.MAX_VALUE
        }
        return if (positionUs >= endUs) positionUs else minOf(positionUs + aheadUs, endUs - 1_000)
    }

    override fun hasPendingData(): Boolean {
        tickBudgetUs = TICK_BUDGET_US
        work()
        return !playing.isSilent || incoming?.isHeld == true || failure != null
    }

    override fun isEnded(): Boolean =
        arriving == null && incoming == null && playing.queue.isEmpty() && playing.sink.isEnded()

    override fun getAudioTrackBufferSizeUs(): Long =
        // Unknown means that ExoPlayer keeps calling every 10 ms instead of when the buffer runs low.
        if (playing.queue.isEmpty() && arriving == null && incoming == null && outgoing == null) playing.sink.audioTrackBufferSizeUs else C.TIME_UNSET

    // Starting, stopping and starting over.

    override fun play() {
        isPlaying = true
        playing.sink.play()
        outgoing?.sink?.play()
    }

    override fun pause() {
        isPlaying = false
        voices.forEach { it.sink.pause() }
    }

    override fun flush() {
        val target = writer // It has the format of what comes next.
        val arrival = arriving
        playing = target
        clearCrossfade()
        other.reset()
        try {
            target.flush()
            if (arrival != null) target.append(arrival)
        } catch (e: AudioSink.ConfigurationException) {
            failure = e.asWriteException()
        }
        target.sink.setVolume(volume)
        if (isPlaying) target.sink.play()
    }

    override fun reset() {
        clearCrossfade()
        isPlaying = false
        voices.forEach { it.reset() }
        voices.forEach { it.sink.setVolume(volume) }
    }

    private fun clearCrossfade() {
        incoming = null
        outgoing = null
        arriving = null
        fadeUs = 0
        aheadUs = 0
        lastPositionUs = C.TIME_UNSET
        failure = null
    }

    override fun release() = voices.forEach { it.sink.release() }

    // Settings, the same for both voices.

    override fun setVolume(volume: Float) {
        this.volume = volume
        if (fadeUs > 0) return crossfade()
        playing.sink.setVolume(volume)
        outgoing?.sink?.setVolume(volume)
    }

    override fun setListener(listener: AudioSink.Listener) {
        this.listener = listener
        voices.forEach { it.sink.setListener(it.Events(listener)) }
    }

    override fun setPlayerId(playerId: PlayerId?) = voices.forEach { it.sink.setPlayerId(playerId) }
    override fun setClock(clock: Clock) = voices.forEach { it.sink.setClock(clock) }
    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) =
        voices.forEach { it.sink.playbackParameters = playbackParameters }
    override fun getPlaybackParameters(): PlaybackParameters = playing.sink.playbackParameters
    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) =
        voices.forEach { it.sink.skipSilenceEnabled = skipSilenceEnabled }
    override fun getSkipSilenceEnabled(): Boolean = playing.sink.skipSilenceEnabled
    override fun setAudioAttributes(audioAttributes: AudioAttributes) = voices.forEach { it.sink.setAudioAttributes(audioAttributes) }
    override fun getAudioAttributes(): AudioAttributes? = playing.sink.audioAttributes
    override fun setAudioSessionId(audioSessionId: Int) = voices.forEach { it.sink.setAudioSessionId(audioSessionId) }
    override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) = voices.forEach { it.sink.setAuxEffectInfo(auxEffectInfo) }
    override fun setPreferredDevice(audioDeviceInfo: AudioDeviceInfo?) = voices.forEach { it.sink.setPreferredDevice(audioDeviceInfo) }
    override fun setVirtualDeviceId(virtualDeviceId: Int) = voices.forEach { it.sink.setVirtualDeviceId(virtualDeviceId) }
    override fun setAudioOutputProvider(audioOutputProvider: AudioOutputProvider) =
        voices.forEach { it.sink.setAudioOutputProvider(audioOutputProvider) }
    override fun enableTunnelingV21() = voices.forEach { it.sink.enableTunnelingV21() }
    override fun disableTunneling() = voices.forEach { it.sink.disableTunneling() }

    @RequiresApi(29)
    override fun setOffloadMode(offloadMode: Int) = voices.forEach { it.sink.setOffloadMode(offloadMode) }

    @RequiresApi(29)
    override fun setOffloadDelayPadding(delayInFrames: Int, paddingInFrames: Int) =
        writer.sink.setOffloadDelayPadding(delayInFrames, paddingInFrames)

    override fun supportsFormat(format: Format): Boolean = playing.sink.supportsFormat(format)
    override fun getFormatSupport(format: Format): Int = playing.sink.getFormatSupport(format)
    override fun getFormatOffloadSupport(format: Format): AudioOffloadSupport = playing.sink.getFormatOffloadSupport(format)
    override fun getAudioCapabilities(): AudioCapabilities? = playing.sink.audioCapabilities

    /** One of the two sounds that can play at the same time. */
    private inner class Voice(val sink: AudioSink, private val processor: SoundProcessor) {
        /** Sound that [sink] hasn't taken yet. Empty unless a crossfade is near. */
        val queue = SoundQueue()

        /** The song whose sound arrived last, and what belongs to it. */
        var config: AudioSink.AudioSinkConfig? = null
            private set
        val uid: Any? get() = config?.uid
        val isPcm: Boolean get() = config?.format?.isPcm == true
        var offsetUs = 0L
            private set

        /** Where the sound begins and ends that arrived since the last start or jump. */
        var startUs = C.TIME_UNSET
            private set
        private var receivedUntilUs = C.TIME_UNSET
        val hasSound: Boolean get() = startUs != C.TIME_UNSET

        /** The end of the song, without the silence that encoders add. */
        val endUs: Long
            get() {
                val format = config?.format
                val paddingUs = if (format == null || format.encoderPadding <= 0) 0 else {
                    format.encoderPadding * C.MICROS_PER_SECOND / format.sampleRate
                }
                return receivedUntilUs - paddingUs
            }

        /** Whether everything has arrived. */
        private var isFinished = false

        /** The sound that [sink] has begun to take. It wants the rest of it before anything else. */
        private var halfTaken: ByteBuffer? = null

        /** Whether [sink] could start to play this very moment: its buffer is full. */
        private var isFull = false
        private var hasFailed = false

        /** Whether [sink] has begun to take the first slice of the queue. */
        private var isSliceHeld = false

        /** Whether [sink] holds sound. */
        val isHeld: Boolean get() = sink.hasPendingData()
        // If the song after it is there already, this one is so short that all of it fits.
        val isPrepared: Boolean get() = isHeld && (isFull || isFinished || arriving != null)
        val isSilent: Boolean get() = queue.isEmpty() && !sink.hasPendingData()

        fun remainingUs(): Long {
            val position = sink.getCurrentPositionUs(false)
            return when {
                position != AudioSink.CURRENT_POSITION_NOT_SET && !isSilent -> (endUs - position).coerceAtLeast(0)
                queue.isEmpty() -> 0
                else -> endUs - startUs
            }
        }

        fun setOffset(offsetUs: Long) {
            this.offsetUs = offsetUs
            give(SoundQueue.Offset(offsetUs))
        }

        fun handleDiscontinuity() = give(SoundQueue.Discontinuity)

        fun configure(config: AudioSink.AudioSinkConfig) {
            // Known before the song's sound arrives, wherever in the queue that is.
            config.uid?.let { processor.expect(it, config.format.metadata?.replayGain()) }
            this.config = config
            give(SoundQueue.Configure(config))
        }

        /** The song in [arrival] comes next in this voice. */
        fun append(arrival: Arrival) {
            arrival.offsetUs?.let(::setOffset)
            if (arrival.discontinuity) handleDiscontinuity()
            arrival.config?.let(::configure)
            startUs = C.TIME_UNSET
            receivedUntilUs = C.TIME_UNSET
            isFinished = false
        }

        private fun give(entry: SoundQueue.Entry) = if (queue.isEmpty()) apply(entry) else queue.add(entry)

        private fun apply(entry: SoundQueue.Entry) = when (entry) {
            is SoundQueue.Offset -> sink.setOutputStreamOffsetUs(entry.offsetUs)
            SoundQueue.Discontinuity -> sink.handleDiscontinuity()
            is SoundQueue.Configure -> sink.configure(entry.config)
            is SoundQueue.Sound -> Unit
        }

        fun write(buffer: ByteBuffer, timeUs: Long, accessUnits: Int): Boolean {
            val format = config?.format?.takeIf { it.isPcm }
            val frameBytes = format?.let { Util.getPcmFrameSize(it.pcmEncoding, it.channelCount) } ?: 1
            val durationUs = if (format == null) 0 else buffer.remaining() / frameBytes * C.MICROS_PER_SECOND / format.sampleRate
            if (halfTaken == null && isNearCrossfade(timeUs)) {
                if (tickBudgetUs <= 0 || queue.bytes > MAX_QUEUED_BYTES) return false
                tickBudgetUs -= durationUs
                queue.addSound(buffer, timeUs, durationUs, frameBytes)
                received(timeUs, durationUs)
                return true
            }
            if (!queue.isEmpty()) return false // Waits for its turn.
            val taken = sink.handleBuffer(buffer, timeUs, accessUnits)
            halfTaken = if (taken) null else buffer
            if (taken || isHeld) received(timeUs, durationUs)
            if (!taken) isFull = true
            return taken
        }

        private fun received(timeUs: Long, durationUs: Long) {
            if (startUs == C.TIME_UNSET) startUs = timeUs
            receivedUntilUs = maxOf(receivedUntilUs, timeUs + durationUs)
        }

        /** Whether sound for [timeUs] has to be queued, so that the next song arrives early enough. */
        private fun isNearCrossfade(timeUs: Long): Boolean {
            val plan = controls.plan ?: return false
            if (plan.toUid == null || plan.fromUid != uid || !isPcm || this !== playing) return false
            val leadUs = MIN_LEAD_US + plan.fadeUs / 4
            return timeUs >= offsetUs + plan.durationUs - plan.fadeUs - leadUs
        }

        /** Gives [sink] as much of the queue as it takes. */
        fun pump() {
            while (!queue.isEmpty()) {
                when (val entry = queue.first()) {
                    is SoundQueue.Sound -> while (entry.slice.hasRemaining() || isSliceHeld || entry.nextSlice()) {
                        isSliceHeld = true
                        if (!sink.handleBuffer(entry.slice, entry.sliceTimeUs, 1)) return
                        isSliceHeld = false
                        hasFailed = false
                    }
                    else -> apply(entry)
                }
                queue.removeFirst()
            }
            if (isFinished) sink.playToEndOfStream()
        }

        /** The sound output broke while queued sound was played. It gets a second chance. */
        fun recover(e: AudioSink.WriteException) {
            if (!hasFailed && e.cause !is AudioSink.ConfigurationException) {
                hasFailed = true
                sink.flush()
                return
            }
            queue.clear() // ExoPlayer starts over anyway.
            isSliceHeld = false
            sink.flush()
            failure = e // ExoPlayer hears about it with the next sound.
        }

        /** Everything has arrived. [pump] tells [sink] when that has got it all. */
        fun finish() {
            isFinished = true
        }

        fun flush() {
            val calls = queue.clear()
            forgetSound()
            sink.flush()
            calls.forEach(::apply)
        }

        fun reset() {
            queue.clear()
            forgetSound()
            config = null
            sink.reset()
        }

        private fun forgetSound() {
            startUs = C.TIME_UNSET
            receivedUntilUs = C.TIME_UNSET
            isFinished = false
            halfTaken = null
            isFull = false
            hasFailed = false
            isSliceHeld = false
        }

        /** Tells ExoPlayer about this voice, as far as it is the one ExoPlayer knows about. */
        inner class Events(private val target: AudioSink.Listener) : AudioSink.Listener {
            private val isReported get() = this@Voice === playing

            override fun onPositionDiscontinuity() {
                if (isReported) target.onPositionDiscontinuity()
            }
            override fun onPositionAdvancing(playoutStartSystemTimeMs: Long) {
                if (isReported) target.onPositionAdvancing(playoutStartSystemTimeMs)
            }
            override fun onUnderrun(bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {
                if (isReported) target.onUnderrun(bufferSize, bufferSizeMs, elapsedSinceLastFeedMs)
            }
            override fun onSkipSilenceEnabledChanged(skipSilenceEnabled: Boolean) {
                if (isReported) target.onSkipSilenceEnabledChanged(skipSilenceEnabled)
            }
            override fun onOffloadBufferEmptying() {
                if (isReported) target.onOffloadBufferEmptying()
            }
            override fun onOffloadBufferFull() {
                if (isReported) target.onOffloadBufferFull()
            }
            override fun onAudioCapabilitiesChanged() {
                if (isReported) target.onAudioCapabilitiesChanged()
            }
            override fun onSilenceSkipped() {
                if (isReported) target.onSilenceSkipped()
            }
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (isReported) target.onAudioSessionIdChanged(audioSessionId)
            }
            override fun onAudioSinkError(audioSinkError: Exception) = target.onAudioSinkError(audioSinkError)
            override fun onAudioTrackInitialized(audioTrackConfig: AudioSink.AudioTrackConfig) =
                target.onAudioTrackInitialized(audioTrackConfig)
            override fun onAudioTrackReleased(audioTrackConfig: AudioSink.AudioTrackConfig) =
                target.onAudioTrackReleased(audioTrackConfig)
        }
    }

    private companion object {
        val AudioSink.AudioSinkConfig.uid: Any? get() = mediaPeriodId?.periodUid
        val Format.isPcm: Boolean get() = sampleMimeType == MimeTypes.AUDIO_RAW
        fun AudioSink.ConfigurationException.asWriteException() =
            AudioSink.WriteException(/* errorCode = */ 0, format, /* isRecoverable = */ false).also { it.initCause(this) }

        /** Queueing begins this long before a crossfade, plus a quarter of its length. */
        const val MIN_LEAD_US = 3_000_000L

        /** About 90 seconds of ordinary music, or 18 seconds of the finest there is. */
        const val MAX_QUEUED_BYTES = 16 * 1024 * 1024

        const val TICK_BUDGET_US = 1_000_000L

        /** A song without a plan is appended to the last one when so little of that is left. */
        const val UNDECIDED_UNTIL_US = 300_000L

        /** Sound is heard up to this long after it was written, longer over Bluetooth. */
        const val SHORTEST_FADE_US = 250_000L

        /** See [reported]. ExoPlayer's limit is 10 s, and the next song needs a moment to get ready. */
        const val MAX_FADE_WITHOUT_AHEAD_US = 8_800_000L
        const val AHEAD_RAMP_US = 16_000_000L
    }
}
