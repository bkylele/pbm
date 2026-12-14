package com.pbm.player.playback

import android.app.Application
import android.content.ComponentName
import android.os.Bundle
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.session.SessionCommand
import com.pbm.player.data.Track
import com.pbm.player.data.ArtworkSource
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch

/**
 * Bridge between the UI and [PlaybackService]: connects a Media3 [MediaController], mirrors the
 * player into [state] and implements every [PlayerActions] command.
 *
 * Commands issued before the controller has connected (for example a tap right after launch)
 * are queued and run once it connects, so no tap is lost.
 *
 * Extension point: new player features add a field to [PlayerUiState], fill it in [refresh],
 * and add a command to [PlayerActions] implemented here.
 */
class PlayerViewModel(application: Application) : AndroidViewModel(application), PlayerActions {

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    /** Mirrors [PlayerUiState.isPlaying]; separate so the position ticker doesn't subscribe to [state]. */
    private val isPlaying = MutableStateFlow(false)

    private var controller: MediaController? = null

    // What the UI needs to animate a song change: the song and queue position it last saw.
    private var shownOccurrenceId: String? = null
    private var shownIndex = C.INDEX_UNSET
    private var skipDirection = SkipDirection.Forward

    /**
     * The direction of the skip the user just asked for. Only used to tell "next" from
     * "previous" in a two-song repeat-all queue, where both land on the same song.
     */
    private var requestedDirection: SkipDirection? = null
    private val pendingCommands = mutableListOf<(MediaController) -> Unit>()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) =
            refresh(
                newQueue = events.contains(Player.EVENT_TIMELINE_CHANGED),
                updateQueue = events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
                ),
            )
    }

    private val controllerFuture = MediaController.Builder(
        application,
        SessionToken(application, ComponentName(application, PlaybackService::class.java)),
    ).buildAsync()

    init {
        viewModelScope.launch {
            val connected = try {
                controllerFuture.await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Could not connect to the playback service", e)
                return@launch
            }
            controller = connected
            connected.addListener(listener)
            pendingCommands.forEach { it(connected) }
            pendingCommands.clear()
            refresh(updateQueue = true)
        }
        viewModelScope.launch { tickPosition() }
    }

    // region PlayerActions

    override fun setPlaybackContextName(name: String) {
        _state.update { it.copy(upcomingContextName = name) }
    }

    override fun playTracks(tracks: List<Track>, startIndex: Int) {
        if (tracks.isEmpty()) return
        val items = tracks.map { it.toMediaItem() }
        val start = startIndex.coerceIn(tracks.indices)
        withController {
            it.setMediaItems(items, start, 0L)
            it.prepare()
            it.play()
        }
    }

    override fun shufflePlay(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        withController { it.shuffleModeEnabled = true }
        // The service's shuffle order puts the start item first, so every track plays once.
        playTracks(tracks, Random.nextInt(tracks.size))
    }

    override fun playAll(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        withController { it.shuffleModeEnabled = false }
        playTracks(tracks, 0)
    }

    override fun enqueue(track: Track, atFront: Boolean) = withController {
        it.sendCustomCommand(QueueCommands.add, QueueCommands.enqueueArgs(track, atFront))
    }

    override fun enqueueAll(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        withController {
            // Keep each Binder transaction small when the user queues a large selection.
            tracks.chunked(QUEUE_BATCH_SIZE).forEach { batch ->
                it.sendCustomCommand(QueueCommands.addAll, QueueCommands.enqueueAllArgs(batch))
            }
        }
    }

    override fun moveQueued(entryId: String, toEntryId: String) = move(QueueCommands.move, entryId, toEntryId)

    override fun moveContext(entryId: String, toEntryId: String) = move(QueueCommands.moveContext, entryId, toEntryId)

    private fun move(command: SessionCommand, entryId: String, toEntryId: String) = withController {
        it.sendCustomCommand(command, Bundle().apply {
            putString(QueueCommands.ENTRY, entryId)
            putString(QueueCommands.DESTINATION, toEntryId)
        })
    }

    override fun removeQueued(entryId: String) = withController {
        it.sendCustomCommand(QueueCommands.remove, Bundle().apply { putString(QueueCommands.ENTRY, entryId) })
    }

    override fun clearQueue() = withController {
        it.sendCustomCommand(QueueCommands.clear, Bundle.EMPTY)
    }

    override fun dismissPlayback() {
        _state.update { it.copy(upcomingContextName = null) }
        withController {
            it.pause()
            it.clearMediaItems()
        }
    }

    override fun togglePlayPause() = withController { player ->
        if (player.playbackState == Player.STATE_ENDED) {
            // The queue finished: start it over from the top (like Spotify / YouTube Music)
            // instead of replaying only the last song.
            val first = player.currentTimeline.getFirstWindowIndex(player.shuffleModeEnabled)
            if (first != C.INDEX_UNSET) player.seekTo(first, 0L)
            player.play()
        } else {
            Util.handlePlayPauseButtonAction(player)
        }
    }

    override fun skipToNext() = withController {
        requestedDirection = SkipDirection.Forward
        it.seekToNext()
    }

    override fun skipToPrevious() = withController {
        requestedDirection = SkipDirection.Backward
        it.seekToPrevious()
    }

    override fun seekTo(positionMs: Long) {
        withController { it.seekTo(positionMs) }
        _state.update { it.copy(positionMs = positionMs) }
    }

    override fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }

    override fun cycleRepeatMode() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    // endregion

    /** Runs [command] now if connected, otherwise as soon as the controller connects. */
    private fun withController(command: (MediaController) -> Unit) {
        val connected = controller
        if (connected != null) command(connected) else pendingCommands += command
    }

    /** Copies the controller's current state into [state]. */
    private fun refresh(newQueue: Boolean = false, updateQueue: Boolean = false) {
        val player = controller ?: return
        val metadata = player.mediaMetadata
        val currentItem = player.currentMediaItem
        updateSkipDirection(player, newQueue)
        isPlaying.value = player.isPlaying
        val old = _state.value
        val (queued, upcomingContext) = if (updateQueue) upcoming(player) else old.queued to old.upcomingContext
        _state.value = PlayerUiState(
            queued = queued,
            upcomingContext = upcomingContext,
            upcomingArtwork = if (updateQueue) player.upcomingIndices(UPCOMING_PRELOAD_COUNT).mapNotNull {
                artworkFor(player.getMediaItemAt(it))
            } else old.upcomingArtwork,
            next = queueEntryAt(player, player.nextMediaItemIndex),
            previous = queueEntryAt(player, player.previousMediaItemIndex),
            upcomingContextName = old.upcomingContextName,
            currentTrackId = currentItem?.mediaId,
            currentEntryId = currentItem?.occurrenceId(player.currentMediaItemIndex),
            title = metadata.title?.toString(),
            artist = metadata.artist?.toString(),
            album = metadata.albumTitle?.toString(),
            artworkUri = currentItem?.mediaMetadata?.artworkUri,
            currentArtwork = currentItem?.let(::artworkFor),
            isPlaying = !Util.shouldShowPlayButton(player),
            positionMs = player.currentPosition,
            durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L,
            maxSeekToPreviousPositionMs = player.maxSeekToPreviousPosition,
            shuffleEnabled = player.shuffleModeEnabled,
            repeatMode = when (player.repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatMode.All
                Player.REPEAT_MODE_ONE -> RepeatMode.One
                else -> RepeatMode.Off
            },
            skipDirection = skipDirection,
        )
    }

    private fun upcoming(player: Player): Pair<List<QueueEntry>, List<QueueEntry>> {
        val queued = mutableListOf<QueueEntry>()
        val context = mutableListOf<QueueEntry>()
        for (index in player.upcomingIndices()) {
            val item = player.getMediaItemAt(index)
            val entry = QueueEntry(item.occurrenceId(index), item.mediaId,
                item.mediaMetadata.title?.toString().orEmpty(),
                item.mediaMetadata.artist?.toString(),
                artwork = artworkFor(item))
            if (item.queueEntryId == null) context += entry else queued += entry
        }
        return queued to context
    }

    private fun queueEntryAt(player: Player, index: Int): QueueEntry? {
        if (index !in 0 until player.mediaItemCount) return null
        val item = player.getMediaItemAt(index)
        return QueueEntry(item.occurrenceId(index), item.mediaId,
            item.mediaMetadata.title?.toString().orEmpty(), item.mediaMetadata.artist?.toString(), artworkFor(item))
    }

    private fun artworkFor(item: MediaItem): ArtworkSource? =
        item.mediaMetadata.artworkUri?.let(ArtworkSource::ImageFile)
            ?: item.localConfiguration?.uri?.let(ArtworkSource::Embedded)

    /**
     * Sets [skipDirection] when the current song changed: Backward if the new song is the one
     * before the old in play order, else Forward (automatic advance, a new queue, ...).
     */
    private fun updateSkipDirection(player: MediaController, newQueue: Boolean) {
        val index = player.currentMediaItemIndex
        val occurrenceId = player.currentMediaItem?.occurrenceId(index)
        if (occurrenceId != shownOccurrenceId) {
            val timeline = player.currentTimeline
            val shuffle = player.shuffleModeEnabled
            val old = shownIndex
            // Indices of a replaced queue mean nothing against the new one.
            skipDirection = if (newQueue || old !in 0 until timeline.windowCount) {
                SkipDirection.Forward
            } else {
                val previous = timeline.getPreviousWindowIndex(old, Player.REPEAT_MODE_ALL, shuffle) == index
                val next = timeline.getNextWindowIndex(old, Player.REPEAT_MODE_ALL, shuffle) == index
                when {
                    previous && next -> requestedDirection ?: SkipDirection.Forward
                    previous -> SkipDirection.Backward
                    else -> SkipDirection.Forward
                }
            }
            requestedDirection = null
        }
        shownOccurrenceId = occurrenceId
        shownIndex = index
    }

    /**
     * The controller doesn't push position changes, so poll it — but only while something is
     * playing and the UI is collecting [state] (it stops collecting when the app is in the
     * background).
     */
    private suspend fun tickPosition() {
        combine(isPlaying, _state.subscriptionCount) { playing, subscribers -> playing && subscribers > 0 }
            .distinctUntilChanged()
            .collectLatest { active ->
                while (active) {
                    delay(PROGRESS_INTERVAL_MS)
                    controller?.let { player -> _state.update { it.copy(positionMs = player.currentPosition) } }
                }
            }
    }

    override fun onCleared() {
        controller?.removeListener(listener)
        controller = null
        pendingCommands.clear()
        // Releases the controller, or cancels the connection if it is still pending.
        MediaController.releaseFuture(controllerFuture)
    }

    companion object {
        /** Creates the view model from the [Application] in its creation extras. */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { PlayerViewModel(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!) }
        }

        private const val TAG = "PlayerViewModel"
        private const val PROGRESS_INTERVAL_MS = 500L
    }
}

private const val QUEUE_BATCH_SIZE = 32
