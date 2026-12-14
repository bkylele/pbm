package com.pbm.player.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline

/** The queue rows and their section boundaries for one playlist and shuffle order. */
internal class QueueOrder(timeline: Timeline, shuffled: Boolean) {
    val size = timeline.windowCount
    private val positions = arrayOfNulls<QueuePosition>(size)
    private val manual = ArrayList<QueueEntry>()
    private val context = ArrayList<QueueEntry>()

    init {
        val window = Timeline.Window()
        var index = timeline.getFirstWindowIndex(shuffled)
        while (index != C.INDEX_UNSET) {
            val item = timeline.getWindow(index, window).mediaItem
            val isManual = item.queueEntryId != null
            positions[index] = QueuePosition(manual.size, context.size, isManual, item)
            val section = if (isManual) manual else context
            section.add(item.toQueueEntry(index))
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffled)
        }
    }

    /** Views over existing rows. A skip only moves the boundary, including on repeat-all wrap. */
    fun after(index: Int, wrap: Boolean): UpcomingQueue {
        val position = positions.getOrNull(index) ?: return UpcomingQueue()
        return UpcomingQueue(
            manual = manual.after(position.manualBefore, position.isManual, wrap),
            context = context.after(position.contextBefore, !position.isManual, wrap),
        )
    }

    /** Checks a source update without creating new queue rows. Call off the application looper. */
    fun matches(timeline: Timeline, shuffled: Boolean): Boolean {
        if (timeline.windowCount != size) return false
        val window = Timeline.Window()
        var index = timeline.getFirstWindowIndex(shuffled)
        for (orderIndex in 0 until size) {
            val position = positions.getOrNull(index) ?: return false
            if (position.manualBefore + position.contextBefore != orderIndex) return false
            val item = timeline.getWindow(index, window).mediaItem
            val indexedItem = position.item
            if (item !== indexedItem && (item != indexedItem || item.occurrenceId(index) != indexedItem.occurrenceId(index))) {
                return false
            }
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffled)
        }
        return index == C.INDEX_UNSET
    }

    private class QueuePosition(
        val manualBefore: Int,
        val contextBefore: Int,
        val isManual: Boolean,
        val item: MediaItem,
    )
}

internal data class UpcomingQueue(
    val manual: List<QueueEntry> = emptyList(),
    val context: List<QueueEntry> = emptyList(),
)

private fun List<QueueEntry>.after(before: Int, containsCurrent: Boolean, wrap: Boolean): List<QueueEntry> {
    val start = before + if (containsCurrent) 1 else 0
    return if (wrap && before > 0) {
        WrappedQueueSection(this, start, size - start + before)
    } else {
        subList(start, size)
    }
}

private class WrappedQueueSection(
    private val rows: List<QueueEntry>,
    private val start: Int,
    override val size: Int,
) : AbstractList<QueueEntry>(), RandomAccess {
    override fun get(index: Int): QueueEntry {
        if (index !in indices) throw IndexOutOfBoundsException("Index $index in a queue section of size $size")
        return rows[(start + index) % rows.size]
    }
}
