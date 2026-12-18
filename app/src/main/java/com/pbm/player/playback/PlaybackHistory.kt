package com.pbm.player.playback

import androidx.media3.common.MediaItem
import com.pbm.player.data.Track
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class HistoryVisit(val entryId: String, val originalEntryId: String, val track: Track) {
    val row = QueueEntry(entryId, track.id, track.title, track.artist, track.artwork, originalEntryId)
}

/** Owned by the playback service. The UI and disk writer read immutable snapshots. */
internal class PlaybackHistory {
    private val _visits = MutableStateFlow(HistorySnapshot())
    val visits = _visits.asStateFlow()
    private var restored = false
    private var discardSavedHistory = false

    fun restore(saved: List<HistoryVisit>) {
        if (restored) return
        restored = true
        if (!discardSavedHistory && saved.isNotEmpty()) {
            _visits.value = HistorySnapshot.of(saved + _visits.value)
        }
    }

    fun remember(item: MediaItem, index: Int) {
        val track = item.toTrack() ?: return
        _visits.value = _visits.value.append(
            HistoryVisit("history:${UUID.randomUUID()}", item.occurrenceId(index), track),
        )
    }

    fun rememberAll(items: List<Pair<MediaItem, Int>>) {
        val passed = items.mapNotNull { (item, index) ->
            item.toTrack()?.let { HistoryVisit("history:${UUID.randomUUID()}", item.occurrenceId(index), it) }
        }
        if (passed.isNotEmpty()) _visits.value = HistorySnapshot.of(_visits.value + passed)
    }

    fun rewind(entryId: String): List<HistoryVisit>? {
        val current = _visits.value
        val start = current.indexOfFirst { it.entryId == entryId }
        if (start < 0) return null
        _visits.value = current.takePrefix(start)
        return current.subList(start, current.size)
    }

    fun move(entryId: String?, destinationId: String?) {
        if (entryId == null || destinationId == null || entryId == destinationId) return
        val current = _visits.value
        val from = current.indexOfFirst { it.entryId == entryId }
        val to = current.indexOfFirst { it.entryId == destinationId }
        if (from < 0 || to < 0) return
        val changed = current.toMutableList()
        changed.add(to, changed.removeAt(from))
        _visits.value = HistorySnapshot.of(changed)
    }

    fun insert(visit: HistoryVisit, index: Int) {
        val changed = _visits.value.toMutableList()
        changed.add(index, visit)
        _visits.value = HistorySnapshot.of(changed)
    }

    fun remove(entryIds: Set<String>) {
        val current = _visits.value
        val remaining = current.filterNot { it.entryId in entryIds }
        if (remaining.size != current.size) _visits.value = HistorySnapshot.of(remaining)
    }

    fun clear() {
        discardSavedHistory = true
        _visits.value = HistorySnapshot()
    }
}

/** Appending usually copies only the last block, even after thousands of visits. */
internal class HistorySnapshot(
    private val blocks: List<List<HistoryVisit>> = emptyList(),
    private val tail: List<HistoryVisit> = emptyList(),
) : AbstractList<HistoryVisit>(), RandomAccess {
    override val size: Int get() = blocks.size * HISTORY_BLOCK_SIZE + tail.size

    override fun get(index: Int): HistoryVisit {
        if (index !in indices) throw IndexOutOfBoundsException("Index $index in a history of size $size")
        return blockAt(index / HISTORY_BLOCK_SIZE)[index % HISTORY_BLOCK_SIZE]
    }

    val rows: List<QueueEntry> = object : AbstractList<QueueEntry>(), RandomAccess {
        override val size: Int get() = this@HistorySnapshot.size
        override fun get(index: Int) = this@HistorySnapshot[index].row
    }

    fun append(visit: HistoryVisit): HistorySnapshot {
        val next = if (tail.size == HISTORY_BLOCK_SIZE) {
            HistorySnapshot(blocks + listOf(tail), listOf(visit))
        } else {
            HistorySnapshot(blocks, tail + visit)
        }
        // Past the cap, the oldest block of visits goes.
        return if (next.size > MAX_HISTORY_VISITS) HistorySnapshot(next.blocks.drop(1), next.tail) else next
    }

    fun takePrefix(size: Int): HistorySnapshot {
        if (size == this.size) return this
        val complete = size / HISTORY_BLOCK_SIZE
        val remaining = size % HISTORY_BLOCK_SIZE
        val last = if (remaining == 0) emptyList() else blockAt(complete).take(remaining)
        return HistorySnapshot(blocks.take(complete), last)
    }

    private fun blockAt(index: Int) = blocks.getOrNull(index) ?: tail

    companion object {
        fun of(visits: List<HistoryVisit>): HistorySnapshot {
            val chunks = visits.takeLast(MAX_HISTORY_VISITS).chunked(HISTORY_BLOCK_SIZE)
            return HistorySnapshot(chunks.dropLast(1), chunks.lastOrNull().orEmpty())
        }
    }
}

private const val HISTORY_BLOCK_SIZE = 32

/**
 * The most visits history keeps, the newest ones: hours of listening to scroll back through,
 * while saving it on every song change stays quick.
 */
internal const val MAX_HISTORY_VISITS = 32 * HISTORY_BLOCK_SIZE
