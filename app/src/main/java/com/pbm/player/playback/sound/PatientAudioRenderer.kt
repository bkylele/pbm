package com.pbm.player.playback.sound

import android.content.Context
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector

/**
 * Media3's audio decoding, except that a song that can't be decoded doesn't cut off what is still
 * to be heard.
 *
 * ExoPlayer stops the sound as soon as it hears of such a failure. That is fine half a second
 * before the end of the song before it, but for a crossfade the next song is opened many seconds
 * early. So the failure is told only when the sound that was already decoded is over.
 */
@OptIn(UnstableApi::class)
internal class PatientAudioRenderer(
    context: Context,
    codecs: MediaCodecAdapter.Factory,
    selector: MediaCodecSelector,
    enableDecoderFallback: Boolean,
    eventHandler: Handler,
    eventListener: AudioRendererEventListener,
    private val sink: CrossfadeSink,
) : MediaCodecAudioRenderer(context, codecs, selector, enableDecoderFallback, eventHandler, eventListener, sink) {
    private var held: ExoPlaybackException? = null

    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
        val failure = held ?: try {
            return super.render(positionUs, elapsedRealtimeUs)
        } catch (e: ExoPlaybackException) {
            if (e.errorCode !in SONG_ERRORS) throw e
            releaseCodec() // It is of no use any more, and can't even be flushed.
            e
        }
        held = failure.takeIf { sink.playsOnWithoutDecoder() }
        if (held == null) throw failure
    }

    // Whoever jumps somewhere else in the meantime doesn't need to hear about it.

    override fun onPositionReset(positionUs: Long, joining: Boolean, sampleStreamIsResetToKeyFrame: Boolean) {
        held = null
        super.onPositionReset(positionUs, joining, sampleStreamIsResetToKeyFrame)
    }

    override fun onDisabled() {
        held = null
        super.onDisabled()
    }

    private companion object {
        /** The decoder fails, or the phone doesn't play such sound. Others break the sound output itself. */
        val SONG_ERRORS = PlaybackException.ERROR_CODE_DECODER_INIT_FAILED..PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED
    }
}
