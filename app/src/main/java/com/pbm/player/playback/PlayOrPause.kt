package com.pbm.player.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util

/** What PBM's own play buttons do, in the app and in the widget. */
@OptIn(UnstableApi::class)
internal fun Player.playOrPause() {
    if (playbackState == Player.STATE_ENDED) {
        seekToTop()
        play()
    } else {
        Util.handlePlayPauseButtonAction(this)
    }
}

/**
 * To the first song in playing order: a finished queue starts over from there (like Spotify and
 * YouTube Music), instead of replaying only its last song.
 */
internal fun Player.seekToTop() {
    val first = currentTimeline.getFirstWindowIndex(shuffleModeEnabled)
    if (first != C.INDEX_UNSET) seekTo(first, 0L)
}
