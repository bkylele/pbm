package com.pbm.player.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class CurrentFirstShuffleOrderTest {

    /** Walks the order from its first index until it ends, returning the visited indices. */
    private fun walk(order: ShuffleOrder): List<Int> {
        val visited = mutableListOf<Int>()
        var i = order.firstIndex
        while (i != C.INDEX_UNSET) {
            check(visited.size <= order.length) { "walk does not terminate" }
            visited += i
            i = order.getNextIndex(i)
        }
        return visited
    }

    private fun assertPermutation(length: Int, visited: List<Int>) {
        assertEquals((0 until length).toList(), visited.sorted())
    }

    @Test
    fun startingAtVisitsEveryIndexOnceStartingFromStartIndex() {
        val order = CurrentFirstShuffleOrder.startingAt(startIndex = 7, length = 20)
        assertEquals(7, order.firstIndex)
        val visited = walk(order)
        assertPermutation(20, visited)
        assertEquals(20, order.length)
        assertEquals(visited.last(), order.lastIndex)
    }

    @Test
    fun everyStartIndexInSmallOrderStartsFirstAndIsPermutation() {
        repeat(20) {
            for (start in 0 until 10) {
                val order = CurrentFirstShuffleOrder.startingAt(start, 10)
                assertEquals("start=$start", start, order.firstIndex)
                assertPermutation(10, walk(order))
            }
        }
    }

    @Test
    fun cloneAndSetStartsAtStartIndex() {
        val order = CurrentFirstShuffleOrder().cloneAndSet(insertionCount = 15, startIndex = 4)
        assertEquals(4, order.firstIndex)
        assertEquals(15, order.length)
        assertPermutation(15, walk(order))
    }

    @Test
    fun unsetStartIndexStillGivesFullPermutation() {
        assertPermutation(5, walk(CurrentFirstShuffleOrder.startingAt(C.INDEX_UNSET, 5)))
    }

    @Test
    fun outOfRangeStartIndexStillGivesFullPermutation() {
        assertPermutation(5, walk(CurrentFirstShuffleOrder.startingAt(99, 5)))
    }

    @Test
    fun singleElementOrder() {
        val order = CurrentFirstShuffleOrder.startingAt(0, 1)
        assertEquals(0, order.firstIndex)
        assertEquals(C.INDEX_UNSET, order.getNextIndex(0))
    }

    @Test
    fun emptyOrder() {
        val order = CurrentFirstShuffleOrder.startingAt(0, 0)
        assertEquals(0, order.length)
        assertEquals(C.INDEX_UNSET, order.firstIndex)
    }

    @Test
    fun cloneAndInsertKeepsCustomClass() {
        val order = CurrentFirstShuffleOrder().cloneAndInsert(insertionIndex = 0, insertionCount = 3)
        assertTrue(order is CurrentFirstShuffleOrder)
        assertEquals(3, order.length)
    }

    @Test
    fun cloneAndClearKeepsCustomClass() {
        val source = CurrentFirstShuffleOrder.startingAt(0, 3)
        val order = source.cloneAndClear()
        assertTrue(order is CurrentFirstShuffleOrder)
        assertEquals(0, order.length)
    }

    @Test
    fun cloneAndRemoveKeepsCustomClass() {
        val source = CurrentFirstShuffleOrder.startingAt(0, 3)
        val order = source.cloneAndRemove(0, 1)
        assertTrue(order is CurrentFirstShuffleOrder)
        assertEquals(2, order.length)
        assertPermutation(2, walk(order))
    }
}
