package com.pbm.player.playback

import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import kotlin.random.Random

/**
 * A random shuffle order whose first item is the one playback starts from.
 *
 * ExoPlayer's default order is a plain random permutation. Starting from an arbitrary item then
 * means the items placed before it in the permutation are only reached after a repeat, so
 * "shuffle play" would stop after a random subset of the songs. This order puts the start item
 * first and shuffles everything else after it, like Spotify and YouTube Music do.
 */
@OptIn(UnstableApi::class)
class CurrentFirstShuffleOrder private constructor(
    private val delegate: ShuffleOrder,
) : ShuffleOrder by delegate {

    /** An empty order, for a player that has no items yet. */
    constructor() : this(DefaultShuffleOrder(0))

    override fun cloneAndSet(insertionCount: Int, startIndex: Int): ShuffleOrder =
        startingAt(startIndex, insertionCount)

    override fun cloneAndInsert(insertionIndex: Int, insertionCount: Int): ShuffleOrder =
        CurrentFirstShuffleOrder(delegate.cloneAndInsert(insertionIndex, insertionCount))

    override fun cloneAndRemove(indexFrom: Int, indexToExclusive: Int): ShuffleOrder =
        CurrentFirstShuffleOrder(delegate.cloneAndRemove(indexFrom, indexToExclusive))

    override fun cloneAndMove(indexFrom: Int, indexToExclusive: Int, newIndexFrom: Int): ShuffleOrder {
        val count = indexToExclusive - indexFrom
        val order = buildList(length) {
            var index = firstIndex
            repeat(length) {
                add(when (index) {
                    in indexFrom until indexToExclusive -> newIndexFrom + index - indexFrom
                    in newIndexFrom until indexFrom -> index + count
                    in indexToExclusive until newIndexFrom + count -> index - count
                    else -> index
                })
                index = getNextIndex(index)
            }
        }
        return of(order)
    }

    override fun cloneAndClear(): ShuffleOrder = CurrentFirstShuffleOrder(delegate.cloneAndClear())

    companion object {
        /** An order that plays the items in exactly [order] (a permutation of their indices). */
        fun of(order: List<Int>): CurrentFirstShuffleOrder =
            CurrentFirstShuffleOrder(DefaultShuffleOrder(order.toIntArray(), Random.nextLong()))

        /** A new order over [length] items with [startIndex] first (if it is in range). */
        fun startingAt(startIndex: Int, length: Int): CurrentFirstShuffleOrder {
            val rest = (0 until length).filter { it != startIndex }.shuffled()
            val order = if (startIndex in 0 until length) listOf(startIndex) + rest else rest
            return CurrentFirstShuffleOrder(DefaultShuffleOrder(order.toIntArray(), Random.nextLong()))
        }
    }
}

/**
 * Turning shuffle on mid-queue keeps the current song and shuffles the rest after it, so every
 * other song still plays once before the queue ends.
 */
@OptIn(UnstableApi::class)
class ShuffleFromCurrent(private val player: ExoPlayer) : Player.Listener {
    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        if (shuffleModeEnabled && player.mediaItemCount > 0) {
            player.setShuffleOrder(
                CurrentFirstShuffleOrder.startingAt(player.currentMediaItemIndex, player.mediaItemCount),
            )
        }
    }
}
