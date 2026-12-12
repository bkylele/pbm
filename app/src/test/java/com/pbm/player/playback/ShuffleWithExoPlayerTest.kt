package com.pbm.player.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Checks the shuffle behavior against a real ExoPlayer (nothing is played): the chosen song comes
 * first and every song is reached exactly once before the queue ends.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ShuffleWithExoPlayerTest {

    private lateinit var player: ExoPlayer

    private fun items(count: Int) = List(count) { MediaItem.fromUri(Uri.parse("content://test/song$it")) }

    @Before
    fun setUp() {
        player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        player.setShuffleOrder(CurrentFirstShuffleOrder())
        player.addListener(ShuffleFromCurrent(player))
    }

    @After
    fun tearDown() = player.release()

    /** Indices in the order the player will play them with shuffle on and repeat off. */
    private fun playOrder(timeline: Timeline): List<Int> {
        val order = mutableListOf<Int>()
        var i = timeline.getFirstWindowIndex(true)
        while (i != C.INDEX_UNSET) {
            order += i
            i = timeline.getNextWindowIndex(i, androidx.media3.common.Player.REPEAT_MODE_OFF, true)
        }
        return order
    }

    @Test
    fun shufflePlayStartsAtTheChosenSongAndPlaysEverySongOnce() {
        repeat(25) {
            val start = it % 12
            player.shuffleModeEnabled = true
            player.setMediaItems(items(12), start, 0L)
            val order = playOrder(player.currentTimeline)
            assertEquals(start, player.currentMediaItemIndex)
            assertEquals(start, order.first())
            assertEquals((0 until 12).toList(), order.sorted())
        }
    }

    @Test
    fun enablingShuffleMidQueueKeepsTheCurrentSongFirst() {
        repeat(25) {
            val current = it % 9
            player.shuffleModeEnabled = false
            player.setMediaItems(items(9), current, 0L)
            player.shuffleModeEnabled = true
            val order = playOrder(player.currentTimeline)
            assertEquals(current, order.first())
            assertEquals((0 until 9).toList(), order.sorted())
        }
    }

    @Test
    fun shuffleOffPlaysInListOrder() {
        player.setMediaItems(items(5), 2, 0L)
        val timeline = player.currentTimeline
        assertEquals(3, timeline.getNextWindowIndex(2, androidx.media3.common.Player.REPEAT_MODE_OFF, false))
        assertEquals(C.INDEX_UNSET, timeline.getNextWindowIndex(4, androidx.media3.common.Player.REPEAT_MODE_OFF, false))
    }
}
