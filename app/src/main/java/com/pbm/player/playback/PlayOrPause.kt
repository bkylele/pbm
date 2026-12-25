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
        // The queue finished: start it over from the top (like Spotify / YouTube Music)
        // instead of replaying only the last song.
        val first = currentTimeline.getFirstWindowIndex(shuffleModeEnabled)
        if (first != C.INDEX_UNSET) seekTo(first, 0L)
        play()
    } else {
        Util.handlePlayPauseButtonAction(this)
    }
}
