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

    /** [order] is ours, over [length] items, and its walk reaches each of them once. */
    private fun assertOrderOf(length: Int, order: ShuffleOrder, what: String) {
        assertTrue("$what: ${order.javaClass}", order is CurrentFirstShuffleOrder)
        assertEquals(what, length, order.length)
        val visited = walk(order)
        assertEquals(what, (0 until length).toList(), visited.sorted())
        assertEquals("$what: first", visited.firstOrNull() ?: C.INDEX_UNSET, order.firstIndex)
        assertEquals("$what: last", visited.lastOrNull() ?: C.INDEX_UNSET, order.lastIndex)
    }

    @Test
    fun aNewOrderHasEveryItemOnceAndTheStartItemFirst() {
        for (length in 0..20) {
            // -1 is C.INDEX_UNSET; length and 99 are out of range too.
            for (start in (-1..length) + 99) {
                val made = mapOf(
                    "startingAt" to CurrentFirstShuffleOrder.startingAt(start, length),
                    "cloneAndSet" to CurrentFirstShuffleOrder.startingAt(0, 3).cloneAndSet(length, start),
                )
                for ((how, order) in made) {
                    val what = "$how($start of $length)"
                    assertOrderOf(length, order, what)
                    if (start in 0 until length) assertEquals(what, start, order.firstIndex)
                }
            }
        }
    }

    /** A change to the items keeps our class, so the next [ShuffleOrder.cloneAndSet] still starts where asked. */
    @Test
    fun changingTheItemsKeepsTheOrderOfTheOthers() {
        for (length in 0..6) {
            val before = CurrentFirstShuffleOrder.startingAt(length / 2, length)
            val walked = walk(before)
            fun check(what: String, newLength: Int, order: ShuffleOrder, kept: List<Int>, keptAfter: (Int) -> Boolean = { true }) {
                assertOrderOf(newLength, order, "$what of $length")
                assertEquals("$what of $length", kept, walk(order).filter(keptAfter))
            }
            check("cloneAndClear", 0, before.cloneAndClear(), emptyList())
            for (at in 0..length) {
                val shifted = walked.map { if (it < at) it else it + 3 }
                check("cloneAndInsert(3 at $at)", length + 3, before.cloneAndInsert(at, 3), shifted) { it !in at until at + 3 }
            }
            for (from in 0..length) for (to in from..length) {
                val count = to - from
                val left = walked.filter { it !in from until to }.map { if (it < from) it else it - count }
                check("cloneAndRemove($from, $to)", length - count, before.cloneAndRemove(from, to), left)
                for (newFrom in 0..length - count) {
                    // The items as they lie after the move, named by where they lay before.
                    val items = (0 until length).toMutableList()
                    val moved = items.subList(from, to).toList()
                    items.subList(from, to).clear()
                    items.addAll(newFrom, moved)
                    check("cloneAndMove($from, $to, $newFrom)", length, before.cloneAndMove(from, to, newFrom), walked.map(items::indexOf))
                }
            }
        }
    }
}
