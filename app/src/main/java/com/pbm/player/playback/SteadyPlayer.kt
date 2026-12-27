package com.pbm.player.playback

import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import java.util.concurrent.CopyOnWriteArraySet

/**
 * The player as the [MediaSession] sees it: a song that goes on after a moment never stopped, a
 * finished queue starts over, and Previous goes back to what was heard last ([queue]).
 *
 * After every seek and skip, ExoPlayer is "buffering" until it has read the new place in the file.
 * For files on the phone that takes a few milliseconds, but the session passed it on, and everyone
 * who follows it saw the music stop and start: KDE Connect made a PC show "now playing" on every
 * seek, and the play button in Android's media controls flashed.
 *
 * Only buffering that interrupts a song is hidden, and only for [PATIENCE_MS]: a song on a cloud
 * drive that really has to load still says so. The session reads the state here whenever it is
 * told about a change, so [Player.Listener]s hear of the player's own changes as before.
 */
@OptIn(UnstableApi::class)
internal class SteadyPlayer(player: Player, private val queue: ManualQueue) : ForwardingPlayer(player) {

    private val handler = Handler(player.applicationLooper)
    private val listeners = CopyOnWriteArraySet<Player.Listener>()

    /** The state before the player's latest change, until the listeners have heard of that change. */
    private var lastHeard = player.playbackState
    private var isShortBreak = false

    private val endPatience = Runnable {
        isShortBreak = false
        listeners.forEach { it.onPlaybackStateChanged(playbackState) }
    }

    init {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                handler.removeCallbacks(endPatience)
                isShortBreak = playbackState == Player.STATE_BUFFERING && lastHeard == Player.STATE_READY
                if (isShortBreak) handler.postDelayed(endPatience, PATIENCE_MS)
                lastHeard = playbackState
            }
        })
    }

    override fun getPlaybackState(): Int {
        val state = super.getPlaybackState()
        // A seek is announced before the change of the state it causes.
        val isHidden = state == Player.STATE_BUFFERING && (isShortBreak || lastHeard == Player.STATE_READY)
        return if (isHidden) Player.STATE_READY else state
    }

    override fun isPlaying(): Boolean = playbackState == Player.STATE_READY && playWhenReady &&
        playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE

    /** What Media3 does before it plays again at the end, for the notification, headsets and cars. */
    override fun seekToDefaultPosition() {
        if (playbackState == Player.STATE_ENDED) seekToTop() else super.seekToDefaultPosition()
    }

    override fun seekToPrevious() = queue.seekToPrevious()

    override fun seekToPreviousMediaItem() = queue.seekToPreviousSong()

    override fun addListener(listener: Player.Listener) {
        listeners += listener
        super.addListener(listener)
    }

    override fun removeListener(listener: Player.Listener) {
        listeners -= listener
        super.removeListener(listener)
    }

    override fun release() {
        handler.removeCallbacks(endPatience)
        super.release()
    }

    private companion object {
        const val PATIENCE_MS = 1_000L
    }
}
