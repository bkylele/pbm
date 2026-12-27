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
import androidx.media3.common.Timeline
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.pbm.player.PbmApplication
import com.pbm.player.data.Album
import com.pbm.player.data.Track
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
import kotlinx.coroutines.withContext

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
    private val history = (application as PbmApplication).playbackHistory
    private val favorites = (application as PbmApplication).favorites
    private val browsing = (application as PbmApplication).browsing
    private val contextName = (application as PbmApplication).playbackContextName

    private val _position = MutableStateFlow(0L)

    /**
     * Playback position in milliseconds: set with [state] and, while playing and collected,
     * polled every half second. Kept out of [state] so a tick only recomposes what
     * shows the position (the seek bar, the mini player's progress), not every screen that takes
     * the whole [PlayerUiState].
     */
    val position: StateFlow<Long> = _position.asStateFlow()

    private val _notFound = MutableStateFlow<String?>(null)

    /** What an assistant was asked for in vain, until the user was told ([notFoundShown]). */
    val notFound: StateFlow<String?> = _notFound.asStateFlow()
    private var search: Job? = null

    /** Mirrors [PlayerUiState.isPlaying]; separate so the position ticker doesn't subscribe to [state]. */
    private val isPlaying = MutableStateFlow(false)

    private var controller: MediaController? = null
    private var queueOrder: QueueOrder? = null
    private var sourceOrderCheck: Job? = null

    // What the UI needs to animate a song change: the song and queue position it last saw.
    private var shownOccurrenceId: String? = null
    private var shownIndex = C.INDEX_UNSET
    private var skipDirection = SkipDirection.Forward

    /**
     * The direction of the skip the user just asked for. Only used to tell "next" from
     * "previous" in a two-song repeat-all queue, where both land on the same song.
     */
    private var requestedDirection: SkipDirection? = null
    private var queueJump: QueueJump? = null
    private data class QueueJump(val entryId: String, val originalEntryId: String?, val direction: SkipDirection)
    private val pendingCommands = mutableListOf<(MediaController) -> Unit>()

    private val listener = object : Player.Listener {
        private var playlistChanged = false

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            // Preparing a source can update its duration without changing the playlist order.
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) playlistChanged = true
        }

        override fun onEvents(player: Player, events: Player.Events) {
            val changed = playlistChanged
            playlistChanged = false
            val previousOrder = queueOrder
            refresh(
                newQueue = changed,
                reorderQueue = events.contains(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED),
            )
            if (previousOrder !== queueOrder) {
                sourceOrderCheck?.cancel()
            } else if (events.contains(Player.EVENT_TIMELINE_CHANGED) && previousOrder != null) {
                checkSourceUpdate(player, previousOrder)
            }
        }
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
            refresh()
        }
        viewModelScope.launch { tickPosition() }
        viewModelScope.launch {
            history.visits.collectLatest { visits ->
                _state.update { it.copy(playbackHistory = visits.rows) }
                // A song that ends is in the history before the controller hears of the next one, and
                // with that [refresh] sets both. What is left are edits of the history itself.
                delay(HISTORY_SETTLES_MS)
                controller?.let { player -> _state.update { it.copy(previous = previousOf(player)) } }
            }
        }
        viewModelScope.launch {
            contextName.collect { name -> _state.update { it.copy(upcomingContextName = name) } }
        }
        viewModelScope.launch {
            favorites.state.collect { _state.update { it.copy(isFavorite = isFavorite(it.currentTrackId)) } }
        }
    }

    // region PlayerActions

    override fun playTracks(tracks: List<Track>, startIndex: Int, contextName: String?) = start(tracks, startIndex, contextName)

    override fun shufflePlay(tracks: List<Track>, clearQueue: Boolean, contextName: String?) {
        // The service's shuffle order puts the start item first, so every track plays once.
        if (tracks.isNotEmpty()) start(tracks, Random.nextInt(tracks.size), contextName, shuffle = true, clearQueue)
    }

    override fun playAll(tracks: List<Track>, contextName: String?) = start(tracks, 0, contextName, shuffle = false)

    override fun shuffleAlbums(albums: List<Album>, clearQueue: Boolean, contextName: String?) =
        // The albums are already in a random order; the player's shuffle would mix their songs.
        start(albumShuffle(albums), 0, contextName, shuffle = false, clearQueue)

    /** Plays [tracks]; [shuffle] null leaves the shuffle mode as it is. */
    private fun start(
        tracks: List<Track>,
        startIndex: Int,
        contextName: String?,
        shuffle: Boolean? = null,
        clearQueue: Boolean = false,
    ) {
        if (tracks.isEmpty()) return
        this.contextName.value = contextName
        val start = startIndex.coerceIn(tracks.indices)
        val items = tracks.mapIndexed { index, track ->
            val item = track.toMediaItem()
            if (clearQueue && index == start) item.withQueueClearRequest() else item
        }
        withController {
            if (shuffle != null) it.shuffleModeEnabled = shuffle
            it.setMediaItems(items, start, 0L)
            it.prepare()
            it.play()
        }
    }

    /**
     * Plays what an assistant was asked for; the service looks it up in the library, see
     * `BrowseTree.playRequestFor`. If there is nothing like it, the player stays as it is and
     * [notFound] says so.
     */
    fun playFromSearch(query: String, extras: Bundle?) {
        search?.cancel()
        search = viewModelScope.launch {
            // Asked first, because the player would go on with its old queue if the service refused.
            val found = withContext(Dispatchers.Default) { browsing.tree().playRequestFor(query, extras) != null }
            _notFound.value = query.takeUnless { found }
            if (found) withController {
                val said = MediaItem.RequestMetadata.Builder().setSearchQuery(query).setExtras(extras).build()
                it.setMediaItem(MediaItem.Builder().setRequestMetadata(said).build())
                it.prepare()
                it.play()
            }
        }
    }

    /** The user was told that there is no [query]. */
    fun notFoundShown(query: String) {
        _notFound.compareAndSet(query, null)
    }

    override fun enqueue(tracks: List<Track>, atFront: Boolean) {
        if (tracks.isEmpty()) return
        // The session is in this process, so Media3 passes the arguments without a Binder
        // transaction (no size limit). One command makes one playlist edit for the whole selection.
        withController { it.sendCustomCommand(QueueCommands.add, QueueCommands.addArgs(tracks, atFront)) }
    }

    override fun moveWithinSection(section: QueueSection, entryId: String, toEntryId: String) = send(QueueCommands.move) {
        putString(QueueCommands.SECTION, section.name)
        putString(QueueCommands.ENTRY, entryId)
        putString(QueueCommands.DESTINATION, toEntryId)
    }

    override fun moveQueueEntry(entryId: String, section: QueueSection, anchorId: String?, after: Boolean) = send(QueueCommands.transfer) {
        putString(QueueCommands.ENTRY, entryId)
        putString(QueueCommands.SECTION, section.name)
        putString(QueueCommands.DESTINATION, anchorId)
        putBoolean(QueueCommands.AFTER, after)
    }

    override fun queueEntry(entryId: String, atFront: Boolean) = send(QueueCommands.queueEntry) {
        putString(QueueCommands.ENTRY, entryId)
        putBoolean(QueueCommands.FRONT, atFront)
    }

    override fun removeQueueEntries(entryIds: Set<String>) = editQueueEntries(QueueCommands.remove, entryIds)

    override fun moveQueueEntriesToEnd(entryIds: Set<String>) = editQueueEntries(QueueCommands.moveToEnd, entryIds)

    private fun editQueueEntries(command: SessionCommand, entryIds: Set<String>) {
        if (entryIds.isNotEmpty()) send(command) { putStringArrayList(QueueCommands.ENTRIES, ArrayList(entryIds)) }
    }

    override fun clearQueue() = send(QueueCommands.clear)

    private fun send(command: SessionCommand, args: Bundle.() -> Unit = {}) = withController {
        it.sendCustomCommand(command, Bundle().apply(args))
    }

    override fun skipToQueueEntry(entryId: String) = withController {
        val visit = history.visits.value.firstOrNull { it.entryId == entryId }
        queueJump = QueueJump(entryId, visit?.originalEntryId, if (visit == null) SkipDirection.Forward else SkipDirection.Backward)
        it.sendCustomCommand(QueueCommands.seek, Bundle().apply { putString(QueueCommands.ENTRY, entryId) })
    }

    override fun dismissPlayback() {
        contextName.value = null
        withController {
            it.pause()
            it.clearMediaItems()
        }
    }

    override fun togglePlayPause() = withController { it.playOrPause() }

    override fun skipToNext() = withController {
        queueJump = null
        requestedDirection = SkipDirection.Forward
        it.seekToNext()
    }

    override fun skipToPrevious() = withController {
        queueJump = null
        requestedDirection = SkipDirection.Backward
        it.sendCustomCommand(QueueCommands.previous, Bundle.EMPTY)
    }

    override fun seekTo(positionMs: Long) {
        withController { it.seekTo(positionMs) }
        showPosition(positionMs)
    }

    override fun seekBy(positionOffsetMs: Long) = withController { player ->
        if (!player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)) return@withController
        val duration = player.duration
        val maxPosition = if (duration == C.TIME_UNSET) Long.MAX_VALUE else duration
        val current = player.currentPosition.coerceAtLeast(0L)
        val offset = positionOffsetMs.coerceAtMost(maxPosition - current)
        val position = (current + offset).coerceAtLeast(0L)
        player.seekTo(position)
        showPosition(position)
    }

    private fun showPosition(positionMs: Long) {
        _position.value = positionMs
        _state.update { it.copy(positionMs = positionMs) }
    }

    override fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }

    /** The song of the queue row [entryId], also when the library doesn't have it (any more). */
    fun queuedTrack(entryId: String): Track? =
        history.visits.value.firstOrNull { it.entryId == entryId }?.track ?: controller?.let { player ->
            (0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).occurrenceId(it) == entryId }
                ?.let { player.getMediaItemAt(it).toTrack() }
        }

    override fun toggleFavorite() = withController {
        it.currentMediaItem?.toTrack()?.let { track -> favorites.set(listOf(track), !isFavorite(track.id)) }
    }

    private fun isFavorite(trackId: String?): Boolean = trackId != null && favorites.state.value?.contains(trackId) == true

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
    private fun refresh(
        newQueue: Boolean = false,
        reorderQueue: Boolean = false,
        replacementOrder: QueueOrder? = null,
    ) {
        val player = controller ?: return
        val metadata = player.mediaMetadata
        val currentItem = player.currentMediaItem
        val index = player.currentMediaItemIndex
        val entryId = currentItem?.occurrenceId(index)
        val moved = index != shownIndex || entryId != shownOccurrenceId
        val repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_ALL -> RepeatMode.All
            Player.REPEAT_MODE_ONE -> RepeatMode.One
            else -> RepeatMode.Off
        }
        val timeline = player.currentTimeline
        val rebuildQueue = newQueue || reorderQueue || replacementOrder != null || queueOrder?.size != timeline.windowCount
        if (rebuildQueue) queueOrder = replacementOrder ?: QueueOrder(timeline, player.shuffleModeEnabled)
        updateSkipDirection(entryId)
        shownIndex = index
        isPlaying.value = player.isPlaying
        val position = player.currentPosition
        _position.value = position
        val old = _state.value
        val queueChanged = rebuildQueue || moved || repeatMode != old.repeatMode
        val upcoming = if (queueChanged) queueOrder?.after(index, repeatMode == RepeatMode.All) else null
        _state.value = PlayerUiState(
            queued = upcoming?.manual ?: old.queued,
            upcomingContext = upcoming?.context ?: old.upcomingContext,
            upcomingArtwork = if (queueChanged) player.upcomingIndices(UPCOMING_PRELOAD_COUNT).mapNotNull {
                player.getMediaItemAt(it).artworkSource()
            } else old.upcomingArtwork,
            next = queueEntryAt(player, player.nextMediaItemIndex),
            previous = previousOf(player),
            upcomingContextName = contextName.value,
            currentTrackId = currentItem?.mediaId,
            currentEntryId = entryId,
            title = metadata.title?.toString(),
            artist = metadata.artist?.toString(),
            album = metadata.albumTitle?.toString(),
            isFavorite = isFavorite(currentItem?.mediaId),
            currentArtwork = currentItem?.artworkSource(),
            isPlaying = !Util.shouldShowPlayButton(player),
            positionMs = position,
            durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L,
            maxSeekToPreviousPositionMs = player.maxSeekToPreviousPosition,
            shuffleEnabled = player.shuffleModeEnabled,
            repeatMode = repeatMode,
            skipDirection = skipDirection,
            playbackHistory = old.playbackHistory,
        )
    }

    /** MediaSession can merge a playlist edit and a duration update under a source-update reason. */
    private fun checkSourceUpdate(player: Player, order: QueueOrder) {
        val timeline = player.currentTimeline
        val shuffled = player.shuffleModeEnabled
        sourceOrderCheck?.cancel()
        sourceOrderCheck = viewModelScope.launch {
            // Duration updates can arrive in batches while skipping. Inspect only the settled
            // immutable timeline, leaving both the controller and frame rendering on main.
            delay(SOURCE_ORDER_CHECK_DELAY_MS)
            val replacement = withContext(Dispatchers.Default) {
                if (order.matches(timeline, shuffled)) null else QueueOrder(timeline, shuffled)
            }
            if (replacement != null && queueOrder === order && controller?.currentTimeline === timeline) {
                refresh(replacementOrder = replacement)
            }
        }
    }

    private fun queueEntryAt(player: Player, index: Int): QueueEntry? {
        if (index !in 0 until player.mediaItemCount) return null
        return player.getMediaItemAt(index).toQueueEntry(index)
    }

    /**
     * Where Previous goes ([ManualQueue.seekToPreviousSong]). With the id that the song will have
     * once it plays, so that its cover stays the same one.
     */
    private fun previousOf(player: Player): QueueEntry? {
        val heard = history.visits.value.lastOrNull()
        return if (heard == null || player.isRightAfter(heard)) queueEntryAt(player, player.previousMediaItemIndex) else heard.row
    }

    /**
     * Sets [skipDirection] when the current song changed: Backward if the new song is the one that
     * [state] shows as the previous one, else Forward (automatic advance, a new queue, ...).
     */
    private fun updateSkipDirection(occurrenceId: String?) {
        if (occurrenceId != shownOccurrenceId) {
            val shown = _state.value
            val jump = queueJump?.takeIf { occurrenceId != null && (occurrenceId == it.entryId || occurrenceId == it.originalEntryId) }
            val isPrevious = occurrenceId != null && occurrenceId == shown.previous?.entryId
            val isNext = occurrenceId == shown.next?.entryId
            skipDirection = when {
                jump != null -> jump.direction
                isPrevious && isNext -> requestedDirection ?: SkipDirection.Forward
                isPrevious -> SkipDirection.Backward
                else -> SkipDirection.Forward
            }
            requestedDirection = null
            queueJump = null
        }
        shownOccurrenceId = occurrenceId
    }

    /**
     * The controller doesn't push position changes, so poll it — but only while something is
     * playing and the UI is collecting [position] (it stops collecting when the app is in the
     * background). Only [position] changes; [state] keeps the position of its last refresh.
     */
    private suspend fun tickPosition() {
        combine(isPlaying, _position.subscriptionCount) { playing, subscribers -> playing && subscribers > 0 }
            .distinctUntilChanged()
            .collectLatest { active ->
                while (active) {
                    delay(PROGRESS_INTERVAL_MS)
                    controller?.let { _position.value = it.currentPosition }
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
        private const val SOURCE_ORDER_CHECK_DELAY_MS = 300L
        private const val HISTORY_SETTLES_MS = 200L
    }
}

/** The songs of [albums], album by album in a random order, each album's songs in album order. */
internal fun albumShuffle(albums: List<Album>, random: Random = Random): List<Track> =
    albums.shuffled(random).flatMap { it.tracks }
