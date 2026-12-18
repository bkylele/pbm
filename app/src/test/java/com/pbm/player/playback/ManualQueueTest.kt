package com.pbm.player.playback

import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.FlagSet
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.MediaSession
import com.pbm.player.data.Track
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ManualQueueTest {
    @Test
    fun aHistoryJumpThroughAnUnchangedShuffleReplaysVisitsBeforeTheContext() {
        val app = RuntimeEnvironment.getApplication()
        val player = ExoPlayer.Builder(app).build()
        val history = PlaybackHistory()
        val queue = ManualQueue(player, history)
        player.addListener(queue)
        val session = MediaSession.Builder(app, player).setCallback(queue).build()
        val controller = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            app.packageName, 0, 0, 0, 0, true, Bundle.EMPTY, true,
        )
        try {
            val items = List(4) { Track("song-$it", Uri.parse("file:///song-$it.mp3"), "Song $it").toMediaItem() }
            player.setMediaItems(items, 1, 0L)
            player.setShuffleOrder(CurrentFirstShuffleOrder.of(listOf(2, 0, 3, 1)))
            player.shuffleModeEnabled = true
            player.repeatMode = Player.REPEAT_MODE_ALL
            player.seekToNextMediaItem()
            player.seekToNextMediaItem()
            assertEquals(listOf("song-1", "song-2"), history.visits.value.map { it.track.id })

            fun tap(id: String) {
                queue.onCustomCommand(session, controller, QueueCommands.seek, Bundle().apply {
                    putString(QueueCommands.ENTRY, id)
                })
            }
            val visits = history.visits.value
            tap(visits.first().entryId)
            assertEquals(visits.first().entryId, player.currentMediaItem?.queueEntryId)
            assertEquals(emptyList<HistoryVisit>(), history.visits.value)
            assertEquals(listOf("song-2", "song-0"), player.upcomingIndices()
                .map(player::getMediaItemAt).filter { it.queueEntryId != null }.map { it.mediaId })
            // A subsequent forward tap absorbs both replay requests in their displayed order.
            tap(items[3].occurrenceId(3))
            assertEquals(3, player.currentMediaItemIndex)
            assertEquals(listOf("song-1", "song-2", "song-0"), history.visits.value.map { it.track.id })
        } finally {
            session.release()
            player.release()
        }
    }

    @Test
    fun songsQueuedWhileNothingPlaysBecomeThePlayingList() {
        val app = RuntimeEnvironment.getApplication()
        val player = ExoPlayer.Builder(app).build()
        val queue = ManualQueue(player, PlaybackHistory())
        player.addListener(queue)
        val session = MediaSession.Builder(app, player).setCallback(queue).build()
        val controller = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            app.packageName, 0, 0, 0, 0, true, Bundle.EMPTY, true,
        )
        try {
            val tracks = List(3) { Track("song-$it", Uri.parse("file:///song-$it.mp3"), "Song $it") }
            queue.onCustomCommand(session, controller, QueueCommands.addAll, QueueCommands.enqueueAllArgs(tracks))
            assertEquals(3, player.mediaItemCount)
            // A list, not one-time requests: repeat-all wraps from the last song to the first.
            assertEquals(listOf(null, null, null), (0 until 3).map { player.getMediaItemAt(it).queueEntryId })
            player.repeatMode = Player.REPEAT_MODE_ALL
            player.seekTo(2, 0L)
            assertEquals(0, player.nextMediaItemIndex)
        } finally {
            session.release()
            player.release()
        }
    }

    @Test
    fun skipsAndSourceUpdatesReuseTheManualEntryIndex() {
        val player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        try {
            var itemReads = 0
            val countedPlayer = object : ExoPlayer by player {
                override fun getMediaItemAt(index: Int): MediaItem {
                    itemReads++
                    return player.getMediaItemAt(index)
                }
            }
            val queue = ManualQueue(countedPlayer)
            val count = 2_001
            val items = List(count) { MediaItem.fromUri("file:///music/$it.mp3") }
            player.setMediaItems(items)
            val transition = Player.Events(FlagSet.Builder().add(Player.EVENT_MEDIA_ITEM_TRANSITION).build())
            queue.onEvents(countedPlayer, transition)
            assertEquals(count, itemReads)
            itemReads = 0
            player.seekToNextMediaItem()
            queue.onEvents(countedPlayer, transition)
            queue.onTimelineChanged(player.currentTimeline, Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE)
            queue.onEvents(countedPlayer, Player.Events(FlagSet.Builder().add(Player.EVENT_TIMELINE_CHANGED).build()))
            assertEquals(0, itemReads)

            // Adding a manual entry invalidates its index. Once it follows the current song in
            // both orders, a transition in shuffle only needs to inspect that one shuffled successor.
            val request = Track("request", Uri.parse("file:///request.mp3"), "Request")
            player.addMediaItem(2, request.toMediaItem("manual"))
            val naturalOrder = ShuffleOrder.DefaultShuffleOrder(IntArray(count + 1) { it }, 0L)
            val listenerThread = Thread.currentThread()
            var nextLookups = 0
            val countedOrder = object : ShuffleOrder by naturalOrder {
                override fun getNextIndex(index: Int): Int {
                    if (Thread.currentThread() === listenerThread) nextLookups++
                    return naturalOrder.getNextIndex(index)
                }
            }
            player.shuffleModeEnabled = true
            player.setShuffleOrder(countedOrder)
            queue.onTimelineChanged(player.currentTimeline, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
            nextLookups = 0
            queue.onEvents(countedPlayer, transition)
            assertEquals(count + 1, itemReads)
            assertEquals(1, nextLookups)
        } finally {
            player.release()
        }
    }

    @Test
    fun leavesTheShuffleOrderAloneWhileShuffleIsOff() {
        val player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        try {
            var shuffleOrderChanges = 0
            val countedPlayer = object : ExoPlayer by player {
                override fun setShuffleOrder(shuffleOrder: ShuffleOrder) {
                    shuffleOrderChanges++
                    player.setShuffleOrder(shuffleOrder)
                }
            }
            player.setShuffleOrder(CurrentFirstShuffleOrder())
            player.addListener(ShuffleFromCurrent(player))
            player.addListener(ManualQueue(countedPlayer))
            val library = List(3_000) { Track("song-$it", Uri.parse("file:///song-$it.mp3"), "Song $it") }
            player.setMediaItems(library.map { it.toMediaItem() }, 1_000, 0L)
            val requests = List(3) { Track("request-$it", Uri.parse("file:///request-$it.mp3"), "Request $it") }
            player.addMediaItems(1_001, requests.mapIndexed { index, track -> track.toMediaItem("request-$index") })
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(0, shuffleOrderChanges)

            // Turning shuffle on starts a new order from the current song, with the requests next.
            player.shuffleModeEnabled = true
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(requests.indices.map { "request-$it" },
                player.upcomingIndices(limit = 3).map { player.getMediaItemAt(it).queueEntryId })
        } finally {
            player.release()
        }
    }

    @Test
    fun aSkipOrSeekCarriesTheQueuedRequestsInOnePlaylistEdit() {
        val player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        try {
            // Each playlist edit copies the whole playlist (and its shuffle order) on the main thread.
            var playlistEdits = 0
            val countedPlayer = object : ExoPlayer by player {
                override fun moveMediaItem(currentIndex: Int, newIndex: Int) {
                    playlistEdits++
                    player.moveMediaItem(currentIndex, newIndex)
                }

                override fun moveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int) {
                    playlistEdits++
                    player.moveMediaItems(fromIndex, toIndex, newIndex)
                }
            }
            val queue = ManualQueue(countedPlayer)
            val library = List(3_000) { Track("song-$it", Uri.parse("file:///song-$it.mp3"), "Song $it") }
            val requests = List(100) { Track("request-$it", Uri.parse("file:///request-$it.mp3"), "Request $it") }
            player.setMediaItems(library.map { it.toMediaItem() }, 1_000, 0L)
            player.addMediaItems(1_001, requests.mapIndexed { index, track -> track.toMediaItem("request-$index") })
            val transition = Player.Events(FlagSet.Builder().add(Player.EVENT_MEDIA_ITEM_TRANSITION).build())
            fun playlist() = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
            val requestIds = requests.map { it.id }
            val songIds = library.map { it.id }

            player.seekTo(999, 0L) // Skip back.
            queue.onEvents(countedPlayer, transition)
            assertEquals(1, playlistEdits)
            assertEquals(songIds.take(1_000) + requestIds + songIds.drop(1_000), playlist())

            player.seekTo(1_500, 0L) // Seek forward, for example from the notification.
            queue.onEvents(countedPlayer, transition)
            assertEquals(2, playlistEdits)
            assertEquals("song-1400", player.currentMediaItem?.mediaId)
            assertEquals(songIds.take(1_401) + requestIds + songIds.drop(1_401), playlist())
        } finally {
            player.release()
        }
    }
}
