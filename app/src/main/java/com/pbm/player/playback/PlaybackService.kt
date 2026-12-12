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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owns the actual player. Running it in a [MediaSessionService] gives background playback, the
 * media notification, lock-screen controls and headset/Bluetooth buttons for free.
 *
 * Besides playing, the service:
 * - shuffles starting from the chosen song ([CurrentFirstShuffleOrder]),
 * - skips files that fail to play instead of stopping the queue,
 * - saves the queue ([QueueStore]) and restores it, paused, the next time it starts.
 *
 * The UI talks to this service only through a Media3 `MediaController` (see [PlayerViewModel]).
 * Extension points: customize the notification here (`setMediaNotificationProvider`), add
 * custom session commands via a `MediaSession.Callback`, or tune the [ExoPlayer] (gapless,
 * crossfade, equalizer audio processors, ...).
 */
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private val scope = MainScope()
    private lateinit var queueStore: QueueStore

    /** Serializes queue file access so two saves never write the file at the same time. */
    private val queueFileDispatcher = Dispatchers.IO.limitedParallelism(1)
    private var saveTracksJob: Job? = null
    private var periodicSaveJob: Job? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        queueStore = QueueStore(this)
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
        player.addListener(ShuffleFromCurrent(player))
        player.addListener(SkipFailedTracks(player))
        player.addListener(SaveQueue(player))

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .build()

        restoreQueue(player)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        mediaSession?.run {
            savePosition(player)
            player.release()
            release()
        }
        mediaSession = null
        scope.cancel()
        super.onDestroy()
    }

    /** Turning shuffle on mid-queue keeps the current song and shuffles the rest after it. */
    @OptIn(UnstableApi::class)
    private class ShuffleFromCurrent(private val player: ExoPlayer) : Player.Listener {
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (shuffleModeEnabled && player.mediaItemCount > 0) {
                player.setShuffleOrder(
                    CurrentFirstShuffleOrder.startingAt(player.currentMediaItemIndex, player.mediaItemCount),
                )
            }
        }
    }

    /**
     * Skips a file that can't be played (corrupt, unsupported codec, deleted, access lost)
     * instead of stopping the whole queue — but only while the user wants playback, so a
     * restored, paused queue doesn't race through its songs on its own.
     */
    private class SkipFailedTracks(private val player: Player) : Player.Listener {
        /** Errors in a row; guards against looping forever when every file fails. */
        private var consecutiveErrors = 0

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) consecutiveErrors = 0
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) consecutiveErrors = 0
        }

        override fun onPlayerError(error: PlaybackException) {
            consecutiveErrors++
            if (player.playWhenReady && player.hasNextMediaItem() && consecutiveErrors < player.mediaItemCount) {
                player.seekToNextMediaItem()
                player.prepare()
            }
        }
    }

    /** Keeps [QueueStore] up to date: the track list when the queue changes, the position often. */
    private inner class SaveQueue(private val player: Player) : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) saveTracks(player)
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                )
            ) {
                savePosition(player)
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            // While playing, also save now and then so a killed process resumes close to where it was.
            periodicSaveJob?.cancel()
            if (isPlaying) {
                periodicSaveJob = scope.launch {
                    while (isActive) {
                        delay(POSITION_SAVE_INTERVAL_MS)
                        savePosition(player)
                    }
                }
            }
        }
    }

    private fun saveTracks(player: Player) {
        val tracks = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).toTrack() }
        saveTracksJob?.cancel()
        saveTracksJob = scope.launch(queueFileDispatcher) { queueStore.saveTracks(tracks) }
    }

    private fun savePosition(player: Player) {
        if (player.mediaItemCount == 0) return
        queueStore.savePosition(
            index = player.currentMediaItemIndex,
            positionMs = player.currentPosition,
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
        )
    }

    /** Puts the last saved queue back, paused, unless something started playing meanwhile. */
    private fun restoreQueue(player: Player) {
        scope.launch {
            val saved = withContext(queueFileDispatcher) { queueStore.load() } ?: return@launch
            if (player.mediaItemCount > 0) return@launch
            player.repeatMode = saved.repeatMode
            player.shuffleModeEnabled = saved.shuffle
            player.setMediaItems(saved.tracks.map { it.toMediaItem() }, saved.index, saved.positionMs)
            player.prepare()
        }
    }

    private companion object {
        const val POSITION_SAVE_INTERVAL_MS = 15_000L
    }
}
