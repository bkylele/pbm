package com.pbm.player.playback

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.pbm.player.data.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Keeps the saved queue ([QueueStore]) in step with [player], and puts it back when the playback
 * service starts again: the track list is written when the queue changes, the position often.
 */
internal class QueueKeeper(
    private val player: ExoPlayer,
    private val store: QueueStore,
    private val history: PlaybackHistory,
    /** Where the playing songs are from, see `PbmApplication.playbackContextName`. */
    private val contextName: MutableStateFlow<String?>,
    /** Of the main thread, ending with the service. */
    private val scope: CoroutineScope,
    /**
     * For the files, one task at a time so two saves never write a file concurrently. It outlives
     * [scope]: a save queued just before the service is destroyed still completes.
     */
    private val files: CoroutineScope,
) : Player.Listener {
    private var saveTracksJob: Job? = null
    private var saveHistoryJob: Job? = null
    private var periodicSaveJob: Job? = null
    private var playlistChanged = false

    /** Set while the saved playlist is put back: it is already in the file. */
    private var restoring = false

    /** What the queue file holds. Only used on [files]. */
    private var savedKey: Key? = null

    private data class Key(
        val trackIds: List<String>,
        val entryIds: Map<Int, String>,
        val contextEntryIds: Map<Int, String>,
        val order: List<Int>,
    )

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
            playlistChanged = true
            if (!restoring) saveTracks()
        }
    }

    override fun onEvents(player: Player, events: Player.Events) {
        val modesChanged = events.containsAny(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED)
        if (modesChanged && player.mediaItemCount == 0) {
            store.saveModes(modes)
        } else if (modesChanged || events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_IS_PLAYING_CHANGED,
            )
        ) {
            savePosition()
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        // While playing, also save now and then so a killed process resumes close to where it was.
        periodicSaveJob?.cancel()
        if (isPlaying) {
            periodicSaveJob = scope.launch {
                while (isActive) {
                    delay(POSITION_SAVE_INTERVAL_MS)
                    savePosition()
                }
            }
        }
    }

    /**
     * Saves the playlist and its shuffled order if they changed. The main thread only takes the
     * (immutable) timeline: listing thousands of songs happens on the file thread, and a
     * newer edit (one command can make several) cancels the save of an older one.
     */
    private fun saveTracks() {
        val timeline = player.currentTimeline
        saveTracksJob?.cancel()
        saveTracksJob = files.launch {
            val tracks = mutableListOf<Track>()
            val entryIds = mutableMapOf<Int, String>()
            val contextEntryIds = mutableMapOf<Int, String>()
            val window = Timeline.Window()
            for (i in 0 until timeline.windowCount) {
                val item = timeline.getWindow(i, window).mediaItem
                val track = item.toTrack() ?: continue
                item.queueEntryId?.let { entryIds[tracks.size] = it }
                item.contextEntryId?.let { contextEntryIds[tracks.size] = it }
                tracks += track
            }
            val order = timeline.playOrder(shuffled = true)
            val key = Key(tracks.map { it.id }, entryIds, contextEntryIds, order)
            ensureActive() // A newer edit is waiting to be saved.
            if (key == savedKey) return@launch
            savedKey = key
            store.saveTracks(tracks, order, entryIds, contextEntryIds)
        }
    }

    private fun savePosition() {
        if (player.mediaItemCount == 0) return
        // A finished queue resumes from its first song, not from the end of its last one.
        val ended = player.playbackState == Player.STATE_ENDED
        val index = if (ended) {
            player.currentTimeline.getFirstWindowIndex(player.shuffleModeEnabled).coerceAtLeast(0)
        } else {
            player.currentMediaItemIndex
        }
        val item = player.getMediaItemAt(index)
        store.savePosition(
            mediaId = item.mediaId,
            entryId = item.queueEntryId ?: item.contextEntryId,
            index = index,
            positionMs = if (ended) 0L else player.currentPosition,
            modes = modes,
            contextName = contextName.value,
        )
    }

    private val modes get() = QueueStore.Modes(player.shuffleModeEnabled, player.repeatMode)

    private class Saved(
        val modes: QueueStore.Modes,
        val queue: QueueStore.SavedQueue?,
        val items: List<MediaItem>,
        val visits: List<HistoryVisit>,
    )

    /** What is on disk. Only for [files]. */
    private fun load(): Saved {
        val queue = store.load()
        savedKey = queue?.shuffleOrder?.let { order ->
            Key(queue.tracks.map { it.id }, queue.entryIds, queue.contextEntryIds, order)
        }
        val items = queue?.tracks.orEmpty().mapIndexed { index, track ->
            track.toMediaItem(queue?.entryIds?.get(index), queue?.contextEntryIds?.get(index))
        }
        // A move or replay can save the playlist before its history file is updated.
        val nativeIds = items.mapTo(HashSet()) { it.queueEntryId ?: it.contextEntryId }
        val visits = if (queue == null) emptyList() else store.loadHistory().filterNot { it.entryId in nativeIds }
        return Saved(store.loadModes(), queue, items, visits)
    }

    /**
     * Puts the last saved queue back, paused — unless the user already did something with the
     * fresh (empty, shuffle off, repeat off) player while the file was being read.
     */
    @OptIn(UnstableApi::class)
    fun restore() = scope.launch {
        val saved = files.async { load() }.await()
        history.restore(saved.visits)
        saveHistoryJob = files.launch {
            history.visits.collectLatest { visits ->
                if (visits.isNotEmpty()) delay(HISTORY_SAVE_DELAY_MS)
                store.saveHistory(visits)
            }
        }
        val untouched = !playlistChanged && player.mediaItemCount == 0 && modes == QueueStore.Modes()
        if (!untouched) return@launch
        player.repeatMode = saved.modes.repeatMode
        player.shuffleModeEnabled = saved.modes.shuffle
        if (saved.queue == null) return@launch
        // Unless the app is about to play something else.
        contextName.compareAndSet(null, saved.queue.contextName)
        restoring = true
        try {
            player.setMediaItems(saved.items, saved.queue.index, saved.queue.positionMs)
            // Continue the same shuffle, so songs already played don't come up again.
            saved.queue.shuffleOrder?.let { player.setShuffleOrder(CurrentFirstShuffleOrder.of(it)) }
        } finally {
            restoring = false
        }
        // Compared with the file just loaded: an unchanged queue isn't written back.
        saveTracks()
        player.prepare()
    }

    /** Saves what isn't on disk yet. Call before the player is released. */
    fun close() {
        savePosition()
        saveHistoryJob?.let { job ->
            job.cancel()
            val visits = history.visits.value
            files.launch { store.saveHistory(visits) }
        }
    }

    private companion object {
        const val POSITION_SAVE_INTERVAL_MS = 15_000L
        const val HISTORY_SAVE_DELAY_MS = 250L
    }
}
