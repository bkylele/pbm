package com.pbm.player.playback.sound

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import com.pbm.player.playback.toTrack

/** Keeps [SoundControls.plan] up to date with what plays and what comes next. */
@OptIn(UnstableApi::class)
internal class CrossfadePlanner(private val player: Player, private val controls: SoundControls) : Player.Listener {
    private val window = Timeline.Window()

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.containsAny(
                Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_REPEAT_MODE_CHANGED,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
            )
        ) update()
    }

    /** Also called when the settings change. */
    fun update() {
        controls.plan = plan(controls.settings.crossfadeSeconds)
    }

    private fun plan(seconds: Int): CrossfadePlan? {
        val timeline = player.currentTimeline
        if (seconds <= 0 || timeline.isEmpty) return null
        val index = player.currentMediaItemIndex
        val uid = timeline.uidOf(index)
        val none = CrossfadePlan(uid)
        val next = player.nextMediaItemIndex
        if (player.repeatMode == Player.REPEAT_MODE_ONE || next == C.INDEX_UNSET || next == index) return none

        timeline.getWindow(index, window)
        val durationUs = window.durationUs
        // Not known until the file has been opened. The timeline changes then.
        if (durationUs == C.TIME_UNSET || window.isDynamic) return none
        val track = window.mediaItem.toTrack()
        val nextItem = timeline.getWindow(next, window).mediaItem
        val nextTrack = nextItem.toTrack()
        val inOrder = !player.shuffleModeEnabled && next == index + 1
        if (track != null && nextTrack != null && track.isFollowedOnAlbumBy(nextTrack, inOrder)) return none

        val nextMs = if (window.durationUs != C.TIME_UNSET) window.durationMs else nextItem.mediaMetadata.durationMs
        val fadeMs = crossfadeMs(seconds, durationUs / 1_000, nextMs?.takeIf { it > 0 } ?: Long.MAX_VALUE)
        return if (fadeMs == 0L) none else CrossfadePlan(uid, durationUs, timeline.uidOf(next), fadeMs * 1_000)
    }

    private fun Timeline.uidOf(windowIndex: Int): Any = getUidOfPeriod(getWindow(windowIndex, window).firstPeriodIndex)
}
