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
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.pbm.player.MainActivity
import com.pbm.player.PbmApplication
import com.pbm.player.data.Track
import com.pbm.player.ui.settings.SettingsPreferences
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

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
    private var manualQueue: ManualQueue? = null
    private val scope = MainScope()
    private lateinit var queueStore: QueueStore
    private val history get() = (application as PbmApplication).playbackHistory

    /**
     * Queue file access, one at a time so two saves never write the file concurrently. Not tied
     * to [scope]: a save queued just before the service is destroyed still completes.
     */
    private val queueFileScope get() = (application as PbmApplication).playbackFiles
    private var saveTracksJob: Job? = null
    private var saveHistoryJob: Job? = null
    private var periodicSaveJob: Job? = null
    private var playlistChanged = false

    private data class SavedQueueKey(
        val trackIds: List<String>,
        val entryIds: Map<Int, String>,
        val contextEntryIds: Map<Int, String>,
        val order: List<Int>,
    )
    private var savedQueueKey: SavedQueueKey? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        queueStore = QueueStore(this)
        val playbackCache = (application as PbmApplication).playbackCache
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(playbackCache.playbackDataSource))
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
        player.preloadConfiguration = ExoPlayer.PreloadConfiguration(NEXT_AUDIO_PRELOAD_US)
        player.setShuffleOrder(CurrentFirstShuffleOrder())
        player.addListener(ShuffleFromCurrent(player))
        val manualQueue = ManualQueue(player, history).also { this.manualQueue = it }
        player.addListener(manualQueue)
        player.addListener(SkipFailedTracks(player))
        player.addListener(SaveQueue(player))
        player.addListener(playbackCache.preloadUpcoming(scope))

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        mediaSession = MediaSession.Builder(this, player)
            .setCallback(manualQueue)
            .setSessionActivity(openApp)
            .build()

        restoreQueue(player)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    /**
     * Called when the user swipes the app away from recent apps. Media3's default keeps the
     * service alive while playback is ongoing, so by default we stop it (which also pauses the
     * player and runs [onDestroy] to save the position). The "keep playing" setting restores
     * the default behavior.
     */
    @OptIn(UnstableApi::class)
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (SettingsPreferences(this).read().keepPlayingWhenClosed) {
            super.onTaskRemoved(rootIntent)
        } else {
            pauseAllPlayersAndStopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            savePosition(player)
            manualQueue?.let(player::removeListener)
            player.release()
            release()
        }
        mediaSession = null
        manualQueue = null
        saveHistoryJob?.let { job ->
            job.cancel()
            val visits = history.visits.value
            queueFileScope.launch { queueStore.saveHistory(visits) }
        }
        scope.cancel()
        super.onDestroy()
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
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                playlistChanged = true
                saveTracks(player)
            }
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
        val tracks = mutableListOf<Track>()
        val entryIds = mutableMapOf<Int, String>()
        val contextEntryIds = mutableMapOf<Int, String>()
        for (i in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(i)
            val track = item.toTrack() ?: continue
            item.queueEntryId?.let { entryIds[tracks.size] = it }
            item.contextEntryId?.let { contextEntryIds[tracks.size] = it }
            tracks += track
        }
        val order = player.currentTimeline.playOrder(shuffled = true)
        val key = SavedQueueKey(tracks.map { it.id }, entryIds, contextEntryIds, order)
        if (key == savedQueueKey) return
        savedQueueKey = key
        saveTracksJob?.cancel()
        saveTracksJob = queueFileScope.launch { queueStore.saveTracks(tracks, order, entryIds, contextEntryIds) }
    }

    private fun savePosition(player: Player) {
        if (player.mediaItemCount == 0) return
        // A finished queue resumes from its first song, not from the end of its last one.
        val ended = player.playbackState == Player.STATE_ENDED
        val index = if (ended) {
            player.currentTimeline.getFirstWindowIndex(player.shuffleModeEnabled).coerceAtLeast(0)
        } else {
            player.currentMediaItemIndex
        }
        val item = player.getMediaItemAt(index)
        queueStore.savePosition(
            mediaId = item.mediaId,
            entryId = item.queueEntryId ?: item.contextEntryId,
            index = index,
            positionMs = if (ended) 0L else player.currentPosition,
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
        )
    }

    /**
     * Puts the last saved queue back, paused — unless the user already did something with the
     * fresh (empty, shuffle off, repeat off) player while the file was being read.
     */
    @OptIn(UnstableApi::class)
    private fun restoreQueue(player: ExoPlayer) {
        scope.launch {
            val (saved, savedHistory) = queueFileScope.async {
                val queue = queueStore.load()
                val visits = if (queue == null) emptyList() else {
                    // A move or replay can save the playlist before its history file is updated.
                    val nativeIds = (queue.entryIds.values + queue.contextEntryIds.values).toHashSet()
                    queueStore.loadHistory().filterNot { it.entryId in nativeIds }
                }
                queue to visits
            }.await()
            history.restore(savedHistory)
            saveHistoryJob = queueFileScope.launch {
                history.visits.collectLatest { visits ->
                    if (visits.isNotEmpty()) delay(HISTORY_SAVE_DELAY_MS)
                    queueStore.saveHistory(visits)
                }
            }
            if (saved == null) return@launch
            val untouched = !playlistChanged && player.mediaItemCount == 0 &&
                !player.shuffleModeEnabled &&
                player.repeatMode == Player.REPEAT_MODE_OFF
            if (!untouched) return@launch
            player.repeatMode = saved.repeatMode
            player.shuffleModeEnabled = saved.shuffle
            val items = saved.tracks.mapIndexed { index, track ->
                track.toMediaItem(saved.entryIds[index], saved.contextEntryIds[index])
            }
            player.setMediaItems(items, saved.index, saved.positionMs)
            // Continue the same shuffle, so songs already played don't come up again.
            saved.shuffleOrder?.let { player.setShuffleOrder(CurrentFirstShuffleOrder.of(it)) }
            player.prepare()
        }
    }

    private companion object {
        const val POSITION_SAVE_INTERVAL_MS = 15_000L
        const val NEXT_AUDIO_PRELOAD_US = 3_000_000L
        const val HISTORY_SAVE_DELAY_MS = 250L
    }
}
