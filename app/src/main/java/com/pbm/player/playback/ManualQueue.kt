package com.pbm.player.playback

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionCommand
import com.pbm.player.data.Track
import com.pbm.player.data.toTracks
import java.util.UUID
import org.json.JSONArray

/** Native playlist entries tagged with an occurrence ID play before the remaining album or list. */
@OptIn(UnstableApi::class)
internal class ManualQueue(
    private val player: ExoPlayer,
    private val history: PlaybackHistory = PlaybackHistory(),
) : Player.Listener {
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

    /** Does one of the [QueueCommands]. False if [command] isn't one. */
    fun run(command: SessionCommand, args: Bundle): Boolean {
        val entry = args.getString(QueueCommands.ENTRY).orEmpty()
        val destination = args.getString(QueueCommands.DESTINATION)
        val section = QueueSection.entries.firstOrNull { it.name == args.getString(QueueCommands.SECTION) }
        val entries = args.getStringArrayList(QueueCommands.ENTRIES).orEmpty().toSet()
        val atFront = args.getBoolean(QueueCommands.FRONT)
        when (command) {
            QueueCommands.add -> enqueue(JSONArray(args.getString(QueueCommands.TRACKS)).toTracks(), atFront)
            QueueCommands.queueEntry -> queueEntry(entry, atFront)
            QueueCommands.move -> if (section != null && destination != null && entry != destination) move(entry, destination, section)
            QueueCommands.transfer -> if (section != null) transfer(entry, section, destination, args.getBoolean(QueueCommands.AFTER))
            QueueCommands.moveToEnd -> editEntries(entries, moveToEnd = true)
            QueueCommands.remove -> editEntries(entries, moveToEnd = false)
            QueueCommands.clear -> {
                history.clear()
                removeItemsAt(pendingIndices())
            }
            QueueCommands.seek -> seekToEntry(entry)
            QueueCommands.previous -> seekToPrevious()
            else -> return false
        }
        return true
    }

    /** What every Previous button does: once a song has been playing for a moment, it starts over first. */
    fun seekToPrevious() {
        if (player.currentPosition > player.maxSeekToPreviousPosition) player.seekTo(0L) else seekToPreviousSong()
    }

    /**
     * Back to the song heard last, whatever list or request it was from: the last row of Played.
     * Before anything was heard, back to the song before this one in the list. The song that is
     * left wasn't heard to its end, so it comes next again (after the requests).
     */
    fun seekToPreviousSong() {
        val current = player.currentMediaItem ?: return
        val currentIndex = player.currentMediaItemIndex
        val heard = history.visits.value.lastOrNull()
        val previous = player.previousMediaItemIndex.takeIf { it != C.INDEX_UNSET && it != currentIndex }
        if (heard == null && previous == null) {
            player.seekTo(0L)
            return
        }
        jumping = true
        aligning = true
        try {
            if (heard != null) history.rewind(heard.entryId)
            if (heard == null || previous != null && player.isRightAfter(heard)) {
                player.seekTo(checkNotNull(previous), 0L)
            } else {
                // From another list, a request, or an order that has changed: put in before this song.
                player.addMediaItem(currentIndex, heard.track.toMediaItem(heard.entryId))
                if (player.shuffleModeEnabled) {
                    editShuffleOrder {
                        remove(currentIndex)
                        add(indexOf(currentIndex + 1), currentIndex)
                    }
                }
                player.seekTo(currentIndex, 0L)
            }
            alignPending()
            // A request leaves the playlist when another song starts.
            if (current.queueEntryId != null) {
                current.toTrack()?.let { player.addMediaItem(player.currentMediaItemIndex + 1, it.toMediaItem(UUID.randomUUID().toString())) }
                alignPending()
            }
        } finally {
            aligning = false
            jumping = false
        }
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
            goOnAfterTheEnd()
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
            goOnAfterTheEnd()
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
                editShuffleOrder {
                    remove(destination)
                    add(indexOf(referenceIndex) + if (placeAfter) 1 else 0, destination)
                }
            }
            if (visit != null) history.remove(setOf(id))
            alignPending()
        } finally {
            aligning = false
        }
        goOnAfterTheEnd()
    }

    private fun rewind(visits: List<HistoryVisit>, current: MediaItem) {
        jumping = true
        try {
            if (visits.size == 1 && current.queueEntryId == null && pendingIndices().isEmpty() && player.isRightAfter(visits.single())) {
                player.seekTo(player.previousMediaItemIndex, 0L)
                return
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

    /** Gives a row the place of another one in the same section. A transition may have consumed either of them. */
    private fun move(id: String, destinationId: String, section: QueueSection) {
        when (section) {
            QueueSection.Played -> history.move(id, destinationId)
            QueueSection.UpNext -> {
                val from = pendingIndexOf(id) ?: return
                val to = pendingIndexOf(destinationId) ?: return
                player.moveMediaItem(from, to)
            }
            QueueSection.Playlist -> moveContext(id, destinationId)
        }
    }

    private fun moveContext(sourceId: String, destinationId: String) {
        val upcoming = player.upcomingIndices().filter { player.getMediaItemAt(it).queueEntryId == null }
        val source = upcoming.indexOfFirst { player.getMediaItemAt(it).occurrenceId(it) == sourceId }
        val destination = upcoming.indexOfFirst { player.getMediaItemAt(it).occurrenceId(it) == destinationId }
        if (source < 0 || destination < 0) return
        val from = upcoming[source]
        val target = upcoming[destination]
        val after = source < destination

        if (player.shuffleModeEnabled) {
            editShuffleOrder {
                remove(from)
                add(indexOf(target) + if (after) 1 else 0, from)
            }
        } else {
            // In repeat-all, the target can be across the end of the playlist. Insert relative
            // to it in the direction shown by the UI, accounting for removing the source first.
            val targetAfterRemoval = if (from < target) target - 1 else target
            player.moveMediaItem(from, targetAfterRemoval + if (after) 1 else 0)
        }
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
        player.addMediaItems(after + 1, items)
        goOnAfterTheEnd()
    }

    /** Once a queue is finished, the play button starts it over. Not if there is a new song after its last one. */
    private fun goOnAfterTheEnd() {
        if (player.playbackState != Player.STATE_ENDED) return
        val next = pendingIndices().firstOrNull() ?: player.upcomingIndices(limit = 1).firstOrNull() ?: return
        player.pause()
        player.seekTo(next, 0L)
        player.prepare()
    }

    /**
     * What the player gets when the user starts a list. The current request, if any, has already
     * started playing. The unplayed ones are carried over, to play right after the chosen song;
     * with [clearQueue] they go, and so does the history.
     */
    fun startFrom(items: List<MediaItem>, startIndex: Int, startPositionMs: Long, clearQueue: Boolean): MediaItemsWithStartPosition {
        if (clearQueue) {
            // Clear history when this occurrence becomes current, omitting the outgoing song.
            historyResetEntryId = items[startIndex].contextEntryId
            return MediaItemsWithStartPosition(items, startIndex, startPositionMs)
        }
        val pending = pendingIndices().map(player::getMediaItemAt)
        val withRequests = if (pending.isEmpty()) items else items.toMutableList().apply { addAll(startIndex + 1, pending) }
        return MediaItemsWithStartPosition(withRequests, startIndex, startPositionMs)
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

        editShuffleOrder {
            removeAll(pending.toSet())
            addAll(indexOf(player.currentMediaItemIndex) + 1, pending)
        }
    }

    /** Lets [edit] rearrange the songs' indices in the order they play in shuffle. */
    private fun editShuffleOrder(edit: MutableList<Int>.() -> Unit) {
        val order = player.currentTimeline.playOrder(shuffled = true).toMutableList().apply(edit)
        player.setShuffleOrder(CurrentFirstShuffleOrder.of(order))
    }
}

/** True when [visit] is of the song before the current one in the playlist. */
internal fun Player.isRightAfter(visit: HistoryVisit): Boolean {
    val previous = previousMediaItemIndex
    return previous != C.INDEX_UNSET && getMediaItemAt(previous).occurrenceId(previous) == visit.originalEntryId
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
