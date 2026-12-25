package com.pbm.player.playback.sound

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink

/** Media3's usual decoders, with a [CrossfadeSink] to play what they decode. */
@OptIn(UnstableApi::class)
internal open class SoundRenderersFactory(context: Context, private val controls: SoundControls) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean,
    ): AudioSink = CrossfadeSink(controls) { processor ->
        voiceBuilder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
            .setAudioProcessors(arrayOf(processor))
            .build()
    }

    /** Tests give their own output here. */
    protected open fun voiceBuilder(context: Context) = DefaultAudioSink.Builder(context)
}

/**
 * Loads enough of a file, and of the next one, for a crossfade. ExoPlayer would otherwise let the
 * loaded part of a local file run down to one second before it reads on, which could happen right
 * when a crossfade needs the rest of the song.
 */
@OptIn(UnstableApi::class)
internal class CrossfadeLoadControl(private val controls: SoundControls) : DefaultLoadControl() {
    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        // Always asked, because the answer depends on the one before.
        val usual = super.shouldContinueLoading(parameters)
        val seconds = controls.settings.crossfadeSeconds
        return usual || seconds > 0 && parameters.playerId != PlayerId.PRELOAD &&
            parameters.bufferedDurationUs < (seconds + EXTRA_SECONDS) * 1_000_000L
    }

    private companion object {
        const val EXTRA_SECONDS = 15
    }
}
