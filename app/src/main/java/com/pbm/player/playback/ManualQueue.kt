package com.pbm.player.playback

import android.os.Bundle
import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.pbm.player.data.Track
import com.pbm.player.data.toJsonArray
import com.pbm.player.data.toTracks
import java.util.UUID
import org.json.JSONArray
import org.json.JSONException

internal object QueueCommands {
    val add = SessionCommand("com.pbm.player.ENQUEUE", Bundle.EMPTY)
    val addAll = SessionCommand("com.pbm.player.ENQUEUE_ALL", Bundle.EMPTY)
    val move = SessionCommand("com.pbm.player.MOVE_QUEUED", Bundle.EMPTY)
    val moveContext = SessionCommand("com.pbm.player.MOVE_CONTEXT", Bundle.EMPTY)
    val moveHistory = SessionCommand("com.pbm.player.MOVE_HISTORY", Bundle.EMPTY)
    val moveToEnd = SessionCommand("com.pbm.player.MOVE_QUEUE_ENTRIES_TO_END", Bundle.EMPTY)
    val transfer = SessionCommand("com.pbm.player.MOVE_QUEUE_ENTRY_TO_SECTION", Bundle.EMPTY)
    val queueEntry = SessionCommand("com.pbm.player.QUEUE_ENTRY", Bundle.EMPTY)
    val remove = SessionCommand("com.pbm.player.REMOVE_QUEUE_ENTRIES", Bundle.EMPTY)
    val clear = SessionCommand("com.pbm.player.CLEAR_QUEUE", Bundle.EMPTY)
    val seek = SessionCommand("com.pbm.player.SEEK_QUEUE_ENTRY", Bundle.EMPTY)

    const val TRACK = "track"
    const val TRACKS = "tracks"
    const val FRONT = "front"
    const val ENTRY = "entry"
    const val ENTRIES = "entries"
    const val DESTINATION = "destination"
    const val SECTION = "section"
    const val AFTER = "after"

    fun enqueueArgs(track: Track, atFront: Boolean) = Bundle().apply {
        putString(TRACK, listOf(track).toJsonArray().toString())
        putBoolean(FRONT, atFront)
    }

    fun enqueueAllArgs(tracks: List<Track>) = Bundle().apply {
        putString(TRACKS, tracks.toJsonArray().toString())
    }
}

/** Native playlist entries tagged with an occurrence ID play before the remaining album or list. */
@OptIn(UnstableApi::class)
internal class ManualQueue(
    private val player: ExoPlayer,
    private val history: PlaybackHistory = PlaybackHistory(),
) : MediaSession.Callback, Player.Listener {
    private var aligning = false
    private var indexedTimeline: Timeline? = null
    private var manualIndices: List<Int> = emptyList()
    private var lastItem = player.currentMediaItem
    private var lastIndex = player.currentMediaItemIndex
    private var jumping = false
    private var historyResetEntryId: String? = null

    /**
     * The player's error, as of the event being delivered. A skip past a failed song prepares
     * the next one inline, which clears [Player.getPlayerError] before the transition arrives.
     */
    private var failed = false

    override fun onPlayerErrorChanged(error: PlaybackException?) {
        failed = error != null
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        val previous = lastItem
        val previousIndex = lastIndex
        lastItem = mediaItem
        lastIndex = player.currentMediaItemIndex
        val resetsHistory = historyResetEntryId?.let { it == mediaItem?.contextEntryId } == true
        if (mediaItem == null || resetsHistory) {
            historyResetEntryId = null
            history.clear()
        } else if (!jumping && !failed && previous != null && // A song that failed didn't play.
            previous.occurrenceId(previousIndex) != mediaItem.occurrenceId(lastIndex)
        ) {
            history.remember(previous, previousIndex)
        }
    }

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        // Source preparation updates durations and seekability, keeping the playlist entries.
        // A playlist edit (including a restored queue) can move or replace any occurrence.
        indexedTimeline = if (reason == Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE &&
            indexedTimeline?.windowCount == timeline.windowCount
        ) timeline else null
    }

    override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
        if (session.isMediaNotificationController(controller)) {
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailablePlayerCommands(PLATFORM_SESSION_PLAYER_COMMANDS)
                .build()
        }
        if (controller.uid != Process.myUid()) return super.onConnect(session, controller)
        val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
            .add(QueueCommands.add).add(QueueCommands.addAll).add(QueueCommands.move).add(QueueCommands.moveContext)
            .add(QueueCommands.moveHistory).add(QueueCommands.moveToEnd)
            .add(QueueCommands.transfer).add(QueueCommands.queueEntry)
            .add(QueueCommands.remove).add(QueueCommands.clear).add(QueueCommands.seek).build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session).setAvailableSessionCommands(commands).build()
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        when (customCommand.customAction) {
            QueueCommands.add.customAction -> {
                val track = try {
                    JSONArray(args.getString(QueueCommands.TRACK).orEmpty()).toTracks().singleOrNull()
                } catch (_: JSONException) {
                    null
                }
                if (track != null) enqueue(track, args.getBoolean(QueueCommands.FRONT))
            }
            QueueCommands.addAll.customAction -> {
                val tracks = try {
                    JSONArray(args.getString(QueueCommands.TRACKS).orEmpty()).toTracks()
                } catch (_: JSONException) {
                    emptyList()
                }
                enqueueAll(tracks)
            }
            QueueCommands.move.customAction -> {
                val from = pendingIndexOf(args.getString(QueueCommands.ENTRY))
                val to = pendingIndexOf(args.getString(QueueCommands.DESTINATION))
                if (from != null && to != null && from != to) player.moveMediaItem(from, to)
            }
            QueueCommands.remove.customAction, QueueCommands.moveToEnd.customAction -> editEntries(
                args.getStringArrayList(QueueCommands.ENTRIES).orEmpty().toSet(),
                moveToEnd = customCommand == QueueCommands.moveToEnd,
            )
            QueueCommands.clear.customAction -> {
                history.clear()
                removeItemsAt(pendingIndices())
            }
            QueueCommands.seek.customAction -> args.getString(QueueCommands.ENTRY)?.let(::seekToEntry)
            QueueCommands.moveContext.customAction -> moveContext(args.getString(QueueCommands.ENTRY), args.getString(QueueCommands.DESTINATION))
            QueueCommands.moveHistory.customAction -> history.move(args.getString(QueueCommands.ENTRY), args.getString(QueueCommands.DESTINATION))
            QueueCommands.transfer.customAction -> {
                val id = args.getString(QueueCommands.ENTRY)
                val section = QueueSection.entries.firstOrNull { it.name == args.getString(QueueCommands.SECTION) }
                if (id != null && section != null) {
                    transfer(id, section, args.getString(QueueCommands.DESTINATION), args.getBoolean(QueueCommands.AFTER))
                }
            }
            QueueCommands.queueEntry.customAction -> args.getString(QueueCommands.ENTRY)?.let {
                queueEntry(it, args.getBoolean(QueueCommands.FRONT))
            }
            else -> return super.onCustomCommand(session, controller, customCommand, args)
        }
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    private fun seekToEntry(id: String) {
        val current = player.currentMediaItem ?: return
        val currentIndex = player.currentMediaItemIndex
        if (current.occurrenceId(currentIndex) == id) {
            player.seekTo(currentIndex, 0L)
            return
        }

        val visits = history.rewind(id)
        if (visits != null) {
            rewind(visits, current)
            return
        }

        // Snapshot the live play order before removing passed requests or changing the cursor.
        val passed = mutableListOf(current to currentIndex)
        val passedRequests = mutableListOf<Int>()
        for (index in player.upcomingIndices()) {
            val item = player.getMediaItemAt(index)
            if (item.occurrenceId(index) == id) {
                val target = index - passedRequests.count { it < index }
                jumping = true
                try {
                    removeItemsAt(passedRequests)
                    player.seekTo(target, 0L)
                    history.rememberAll(passed)
                } finally {
                    jumping = false
                }
                return
            }
            passed.add(item to index)
            if (item.queueEntryId != null) passedRequests.add(index)
        }
    }

    private fun editEntries(entryIds: Set<String>, moveToEnd: Boolean) {
        if (entryIds.isEmpty() || player.currentMediaItem == null) return
        val indices = mutableListOf<Int>()
        val items = mutableListOf<MediaItem>()
        if (moveToEnd) {
            for (visit in history.visits.value) {
                if (visit.entryId in entryIds) items.add(visit.track.toMediaItem(visit.entryId))
            }
        }
        for (index in player.upcomingIndices()) {
            val item = player.getMediaItemAt(index)
            val id = item.occurrenceId(index)
            if (id !in entryIds) continue
            if (moveToEnd) {
                val request = if (item.queueEntryId != null) item else item.toTrack()?.toMediaItem(id)
                if (request == null) continue
                items.add(request)
            }
            indices.add(index)
        }
        // Current is excluded by upcomingIndices, even when repeat-all wraps around it.
        removeItemsAt(indices)
        if (items.isNotEmpty()) {
            val after = pendingIndices().lastOrNull() ?: player.currentMediaItemIndex
            player.addMediaItems(after + 1, items)
        }
        // Schedule the updated playlist before dropping history rows that were moved into it.
        history.remove(entryIds)
    }

    private fun removeItemsAt(indices: List<Int>) {
        val sorted = indices.sortedDescending()
        var offset = 0
        while (offset < sorted.size) {
            val endExclusive = sorted[offset] + 1
            var first = sorted[offset++]
            while (offset < sorted.size && sorted[offset] == first - 1) first = sorted[offset++]
            player.removeMediaItems(first, endExclusive)
        }
    }

    private fun queueEntry(id: String, atFront: Boolean) {
        val currentIndex = player.currentMediaItemIndex
        val current = player.currentMediaItem ?: return
        if (id == current.occurrenceId(currentIndex)) {
            val after = if (atFront) currentIndex else pendingIndices().lastOrNull() ?: currentIndex
            current.toTrack()?.let { player.addMediaItem(after + 1, it.toMediaItem(UUID.randomUUID().toString())) }
        } else {
            transfer(id, QueueSection.UpNext, anchorId = null, after = !atFront)
        }
    }

    private fun transfer(id: String, section: QueueSection, anchorId: String?, after: Boolean) {
        if (player.currentMediaItem == null || id == anchorId) return
        val played = history.visits.value
        val visit = played.firstOrNull { it.entryId == id }
        val upcoming = player.upcomingIndices()
        val from = if (visit == null) upcoming.firstOrNull { player.getMediaItemAt(it).occurrenceId(it) == id } else null
        if (visit == null && from == null) return

        if (section == QueueSection.Played) {
            if (visit != null) return // Within-section dragging uses the history reorder command.
            val index = if (anchorId == null) {
                if (after) played.size else 0
            } else {
                val anchor = played.indexOfFirst { it.entryId == anchorId }
                if (anchor < 0) return
                anchor + if (after) 1 else 0
            }
            val nativeIndex = checkNotNull(from)
            val track = player.getMediaItemAt(nativeIndex).toTrack() ?: return
            player.removeMediaItem(nativeIndex)
            history.insert(HistoryVisit(id, id, track), index)
            return
        }

        val manual = section == QueueSection.UpNext
        val candidates = upcoming.filter { index ->
            index != from && (player.getMediaItemAt(index).queueEntryId != null) == manual
        }
        val anchor = if (anchorId == null) {
            if (after) candidates.lastOrNull() else candidates.firstOrNull()
        } else {
            candidates.firstOrNull { player.getMediaItemAt(it).occurrenceId(it) == anchorId } ?: return
        }
        // The moved request can't be its own reference: in shuffle it would land before the current song.
        val reference = anchor ?: (if (manual) null else pendingIndices().lastOrNull { it != from })
            ?: player.currentMediaItemIndex
        val placeAfter = anchor == null || after
        val boundary = reference + if (placeAfter) 1 else 0
        val destination = boundary - if (from != null && from < boundary) 1 else 0

        // ExoPlayer publishes timeline changes inline. Align requests once, after the
        // occurrence has its final tag, position, and shuffle order.
        aligning = true
        try {
            if (from == null) {
                val track = checkNotNull(visit).track
                val item = if (manual) track.toMediaItem(entryId = id) else track.toMediaItem(contextEntryId = id)
                player.addMediaItem(destination, item)
            } else {
                val item = player.getMediaItemAt(from)
                if (if (manual) item.queueEntryId == null else item.contextEntryId == null) {
                    player.replaceMediaItem(from, item.withOccurrenceId(id, manual))
                }
                if (from != destination) player.moveMediaItem(from, destination)
            }
            if (!manual && player.shuffleModeEnabled) {
                val adjusted = reference - if (from != null && from < reference) 1 else 0
                val referenceIndex = adjusted + if (destination <= adjusted) 1 else 0
                val order = player.currentTimeline.playOrder(shuffled = true).toMutableList()
                order.remove(destination)
                order.add(order.indexOf(referenceIndex) + if (placeAfter) 1 else 0, destination)
                player.setShuffleOrder(CurrentFirstShuffleOrder.of(order))
            }
            if (visit != null) history.remove(setOf(id))
            alignPending()
        } finally {
            aligning = false
        }
    }

    private fun rewind(visits: List<HistoryVisit>, current: MediaItem) {
        jumping = true
        try {
            if (visits.size == 1 && current.queueEntryId == null && pendingIndices().isEmpty()) {
                val repeat = if (player.repeatMode == Player.REPEAT_MODE_ALL) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
                val previous = player.currentTimeline.getPreviousWindowIndex(
                    player.currentMediaItemIndex, repeat, player.shuffleModeEnabled,
                )
                if (previous != C.INDEX_UNSET && player.getMediaItemAt(previous).occurrenceId(previous) == visits.single().originalEntryId) {
                    player.seekTo(previous, 0L)
                    return
                }
            }
            // Every visit after the target becomes a one-shot request, independent of its
            // original section. Resume through the live song before the pending queue.
            val replay = visits.map { it.track.toMediaItem(it.entryId) }.toMutableList()
            current.toTrack()?.let { replay.add(it.toMediaItem(UUID.randomUUID().toString())) }
            player.addMediaItems(player.currentMediaItemIndex + 1, replay)
            // Anchor the whole block to the live song before seeking into it, also in shuffle.
            alignPending()
            player.seekTo(player.currentMediaItemIndex + 1, 0L)
        } finally {
            jumping = false
        }
    }

    private fun moveContext(sourceId: String?, destinationId: String?) {
        if (sourceId == null || destinationId == null || sourceId == destinationId) return
        val upcoming = player.upcomingIndices().filter { player.getMediaItemAt(it).queueEntryId == null }
        val source = upcoming.indexOfFirst { player.getMediaItemAt(it).occurrenceId(it) == sourceId }
        val destination = upcoming.indexOfFirst { player.getMediaItemAt(it).occurrenceId(it) == destinationId }
        if (source < 0 || destination < 0) return // A transition may have consumed either song.
        val from = upcoming[source]
        val target = upcoming[destination]
        val after = source < destination

        if (player.shuffleModeEnabled) {
            val order = player.currentTimeline.playOrder(shuffled = true).toMutableList()
            order.removeAt(order.indexOf(from))
            order.add(order.indexOf(target) + if (after) 1 else 0, from)
            player.setShuffleOrder(CurrentFirstShuffleOrder.of(order))
        } else {
            // In repeat-all, the target can be across the end of the playlist. Insert relative
            // to it in the direction shown by the UI, accounting for removing the source first.
            val targetAfterRemoval = if (from < target) target - 1 else target
            player.moveMediaItem(from, targetAfterRemoval + if (after) 1 else 0)
        }
    }

    private fun enqueue(track: Track, atFront: Boolean) {
        enqueue(listOf(track), atFront)
    }

    private fun enqueueAll(tracks: List<Track>) {
        enqueue(tracks, atFront = false)
    }

    private fun enqueue(tracks: List<Track>, atFront: Boolean) {
        if (tracks.isEmpty()) return
        if (player.mediaItemCount == 0) {
            // Nothing is playing: the songs become the playing list rather than one-time
            // requests, so repeat and shuffle apply to them like to any list.
            player.setMediaItems(tracks.map { it.toMediaItem() })
            player.prepare()
            return
        }

        val items = tracks.map { it.toMediaItem(UUID.randomUUID().toString()) }
        val current = player.currentMediaItemIndex
        val after = if (atFront) current else pendingIndices().lastOrNull() ?: current
        val ended = player.playbackState == Player.STATE_ENDED
        player.addMediaItems(after + 1, items)
        if (ended) {
            player.pause()
            player.seekTo(after + 1, 0L)
            player.prepare()
        }
    }

    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        if (startIndex !in mediaItems.indices || mediaItems.any { it.localConfiguration == null }) {
            return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
        }
        val selected = mediaItems[startIndex]
        if (controller.uid == Process.myUid() && selected.requestsQueueClear && selected.contextEntryId != null) {
            // Clear history when this occurrence becomes current, omitting the outgoing song.
            historyResetEntryId = selected.contextEntryId
            val items = mediaItems.toMutableList()
            items[startIndex] = selected.buildUpon().setRequestMetadata(MediaItem.RequestMetadata.EMPTY).build()
            return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(items, startIndex, startPositionMs))
        }
        return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(withRequests(mediaItems, startIndex), startIndex, startPositionMs))
    }

    /**
     * The current request, if any, has already started playing. Carry the unplayed requests
     * over to the new context, immediately after the selected song.
     */
    private fun withRequests(items: List<MediaItem>, startIndex: Int): List<MediaItem> {
        val pending = pendingIndices().map(player::getMediaItemAt)
        return if (pending.isEmpty()) items else items.toMutableList().apply { addAll(startIndex + 1, pending) }
    }

    /**
     * What the player gets when a list is started from outside the app (a car): the same as when
     * the app starts it. With [shuffle] true it begins with any song, and with [clearQueue] nothing
     * else is left; false plays it in order; null leaves the player's shuffle as it is.
     */
    fun startFrom(items: List<MediaItem>, startIndex: Int, shuffle: Boolean?, clearQueue: Boolean): MediaSession.MediaItemsWithStartPosition {
        val start = if (shuffle == true) items.indices.random() else startIndex
        if (shuffle != null) player.shuffleModeEnabled = shuffle
        if (shuffle == true && clearQueue) {
            historyResetEntryId = items[start].contextEntryId
            return MediaSession.MediaItemsWithStartPosition(items, start, 0L)
        }
        return MediaSession.MediaItemsWithStartPosition(withRequests(items, start), start, 0L)
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        val previous = oldPosition.mediaItem?.queueEntryId ?: return
        if (previous != newPosition.mediaItem?.queueEntryId) {
            pendingIndexOf(previous)?.let(player::removeMediaItem)
        }
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (aligning || !events.containsAny(
                Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
            )
        ) return
        aligning = true
        try {
            alignPending()
        } finally {
            aligning = false
        }
    }

    private fun pendingIndices(): List<Int> {
        val timeline = player.currentTimeline
        // A nested move or removal can take effect before its listener callback is delivered.
        if (indexedTimeline !== timeline) {
            manualIndices = (0 until timeline.windowCount).filter { player.getMediaItemAt(it).queueEntryId != null }
            indexedTimeline = timeline
        }
        val current = player.currentMediaItemIndex
        return if (current in manualIndices) manualIndices.filterNot { it == current } else manualIndices
    }

    private fun pendingIndexOf(id: String?): Int? = id?.let {
        pendingIndices().firstOrNull { index -> player.getMediaItemAt(index).queueEntryId == id }
    }

    private fun alignPending() {
        var pending = pendingIndices()
        if (pending.isEmpty()) return
        // A seek from the notification or a skip backwards can change the current album song.
        // Carry the pending block with it in natural order as well as shuffled order.
        val currentIndex = player.currentMediaItemIndex
        if (pending.first() != currentIndex + 1 || pending.last() != currentIndex + pending.size) {
            if (pending.last() - pending.first() == pending.lastIndex) {
                // Usually still one block. Each edit copies the whole playlist, so move it at once.
                val newIndex = if (pending.first() < currentIndex) currentIndex - pending.lastIndex else currentIndex + 1
                player.moveMediaItems(pending.first(), pending.last() + 1, newIndex)
            } else {
                val ids = pending.map { player.getMediaItemAt(it).queueEntryId }
                ids.asReversed().forEach { id ->
                    val index = pendingIndexOf(id) ?: return@forEach
                    val destination = player.currentMediaItemIndex + if (index < player.currentMediaItemIndex) 0 else 1
                    if (index != destination) player.moveMediaItem(index, destination)
                }
            }
            pending = pendingIndices()
        }
        // The shuffled order is only read in shuffle, and turning shuffle on replaces it
        // (ShuffleFromCurrent). Keeping it in step meanwhile would cost another playlist edit.
        if (!player.shuffleModeEnabled) return

        val timeline = player.currentTimeline
        var next = player.currentMediaItemIndex
        val shuffleAligned = pending.all { index ->
            next = timeline.getNextWindowIndex(next, Player.REPEAT_MODE_OFF, true)
            next == index
        }
        if (shuffleAligned) return

        val old = timeline.playOrder(shuffled = true)
        val pendingSet = pending.toSet()
        val order = old.filterNot { it in pendingSet }.toMutableList()
        val current = order.indexOf(player.currentMediaItemIndex)
        if (current < 0) return
        order.addAll(current + 1, pending)
        player.setShuffleOrder(CurrentFirstShuffleOrder.of(order))
    }

    private companion object {
        /**
         * What the media notification's controller may do. Media3 also applies these commands
         * to the platform session (lock screen, system media controls, Bluetooth), so leaving
         * out [Player.COMMAND_GET_TIMELINE] keeps Media3 from copying the queue to the system.
         *
         * Media3 copies the queue every time the timeline changes, and the timeline changes the
         * first time each song is opened (the player learns its exact length). With thousands
         * of songs, the copy (thousands of queue items, sent to the system in many blocking IPC
         * calls) ran on the main thread right as a skip to a song not played before took
         * effect, and stuttered the artwork swipe. The notification, lock screen and headset
         * controls don't need the queue: titles, artwork, play/pause, skip and seek still work.
         */
        val PLATFORM_SESSION_PLAYER_COMMANDS: Player.Commands =
            MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                .remove(Player.COMMAND_GET_TIMELINE)
                .build()
    }
}

internal fun Timeline.playOrder(shuffled: Boolean): List<Int> = buildList(windowCount) {
    var index = getFirstWindowIndex(shuffled)
    while (index != C.INDEX_UNSET && size < windowCount) {
        add(index)
        index = getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffled)
    }
}

/** Future occurrences in playback order. Repeat-all wraps once and repeat-one keeps the queue editable. */
internal fun Player.upcomingIndices(limit: Int = Int.MAX_VALUE): List<Int> {
    val timeline = currentTimeline
    var index = currentMediaItemIndex
    if (index !in 0 until timeline.windowCount) return emptyList()
    val repeat = if (repeatMode == Player.REPEAT_MODE_ALL) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
    val shuffle = shuffleModeEnabled
    return buildList {
        for (step in 1..minOf(limit, timeline.windowCount - 1)) {
            index = timeline.getNextWindowIndex(index, repeat, shuffle)
            if (index == C.INDEX_UNSET) break
            add(index)
        }
    }
}
