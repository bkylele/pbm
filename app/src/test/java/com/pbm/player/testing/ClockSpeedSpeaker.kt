package com.pbm.player.testing

import android.media.AudioTrack
import android.os.SystemClock
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowAudioTrack

/**
 * Lets the real service's songs last as long as they are, in Android's simulated time.
 *
 * Robolectric's own sound output has played everything the moment it gets it. A song of four
 * seconds then ends within a few steps of a test, and on a busy computer before the test looks.
 * Use it with `@Config(shadows = [ClockSpeedSpeaker::class])`.
 */
@Implements(AudioTrack::class)
class ClockSpeedSpeaker : ShadowAudioTrack() {
    @RealObject private lateinit var track: AudioTrack
    private var heardFrames = 0.0
    private var updatedMs = 0L

    @Implementation
    public override fun play() {
        updatedMs = SystemClock.elapsedRealtime()
        super.play()
    }

    @Implementation
    public override fun flush() {
        heardFrames = 0.0
        super.flush()
    }

    @Implementation
    public override fun getPlaybackHeadPosition(): Int {
        val now = SystemClock.elapsedRealtime()
        if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
            val writtenFrames = super.getPlaybackHeadPosition()
            heardFrames = minOf(heardFrames + (now - updatedMs) * track.sampleRate / 1_000.0, writtenFrames.toDouble())
        }
        updatedMs = now
        return heardFrames.toInt()
    }
}
