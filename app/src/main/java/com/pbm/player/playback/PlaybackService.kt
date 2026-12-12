package com.pbm.player.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.pbm.player.MainActivity

/**
 * Owns the actual player. Running it in a [MediaSessionService] gives background playback, the
 * media notification, lock-screen controls and headset/Bluetooth buttons for free.
 *
 * The UI talks to this service only through a Media3 `MediaController` (see [PlayerViewModel]).
 * Extension points: customize the notification here (`setMediaNotificationProvider`), add
 * custom session commands via a `MediaSession.Callback`, or tune the [ExoPlayer] (gapless,
 * crossfade, equalizer audio processors, ...).
 */
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true) // Pause when headphones are unplugged.
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.setShuffleOrder(CurrentFirstShuffleOrder())
        player.addListener(object : Player.Listener {
            /** Errors in a row; guards against looping forever when every file fails. */
            private var consecutiveErrors = 0

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) consecutiveErrors = 0
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                // A new queue starts with a clean slate.
                if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) consecutiveErrors = 0
            }

            override fun onPlayerError(error: PlaybackException) {
                // Skip a file that can't be played (corrupt, unsupported codec, removed) instead
                // of stopping the whole queue.
                consecutiveErrors++
                if (player.hasNextMediaItem() && consecutiveErrors < player.mediaItemCount) {
                    player.seekToNextMediaItem()
                    player.prepare()
                }
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                // Turning shuffle on mid-queue: keep the current song and shuffle the rest after it.
                if (shuffleModeEnabled && player.mediaItemCount > 0) {
                    player.setShuffleOrder(
                        CurrentFirstShuffleOrder.startingAt(player.currentMediaItemIndex, player.mediaItemCount),
                    )
                }
            }
        })

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
