package com.pbm.player.playback

import android.app.Application
import android.content.Context
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.pbm.player.PbmApplication
import com.pbm.player.data.Track
import com.pbm.player.testing.ClockSpeedSpeaker
import com.pbm.player.testing.PLAYER_STEP
import com.pbm.player.testing.connectNotificationController
import com.pbm.player.testing.ownSession
import com.pbm.player.testing.silentSong
import com.pbm.player.testing.startBindablePlaybackService
import com.pbm.player.testing.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.io.File
import java.time.Duration

/** Records what Media3 tells the platform media session, which other apps listen to, instead of sending it. */
@Implements(android.media.session.MediaSession::class)
class RecordingPlatformSession {
    @Implementation
    protected fun setPlaybackState(state: PlaybackState?) {
        state?.let(states::add)
    }

    @Implementation
    protected fun setMetadata(metadata: MediaMetadata?) {
        title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
    }

    @Implementation
    protected fun setQueue(queue: List<android.media.session.MediaSession.QueueItem>?) {
        largestQueue = maxOf(largestQueue, queue?.size ?: 0)
    }

    companion object {
        @JvmStatic var largestQueue = 0
        @JvmStatic var title: String? = null
        @JvmStatic val states = mutableListOf<PlaybackState>()
    }
}

/**
 * The system's media controls (notification, lock screen, Bluetooth) next to a large queue,
 * against the real [PlaybackService] and ExoPlayer playing real (silent) audio files.
 *
 * Media3 mirrors the queue into the platform session whenever the timeline changes, and the
 * timeline changes the first time each song is opened. With thousands of songs, that copy ran
 * on the main thread on every skip to a song not played before, and stuttered the artwork swipe.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], shadows = [RecordingPlatformSession::class, ClockSpeedSpeaker::class])
class SystemMediaControlsTest {

    private val app: Application = RuntimeEnvironment.getApplication()
    private lateinit var service: ServiceController<PlaybackService>
    private var notificationController: ListenableFuture<MediaController>? = null

    @Before
    fun setUp() {
        File(app.filesDir, "queue.json").delete()
        QueueStore(app).saveHistory(emptyList())
        app.getSharedPreferences("playback", Context.MODE_PRIVATE).edit().clear().commit()
        RecordingPlatformSession.largestQueue = 0
        RecordingPlatformSession.title = null
        RecordingPlatformSession.states.clear()
        service = startBindablePlaybackService(app)
    }

    @After
    fun tearDown() {
        notificationController?.let(MediaController::releaseFuture)
        service.destroy()
    }

    private val session: MediaSession by lazy { service.ownSession() }

    private fun connectNotificationController(): MediaController =
        connectNotificationController(app, session).also { notificationController = it }.get()

    private fun songs(count: Int, seconds: Int = 4): List<Track> {
        val folder = File(app.cacheDir, "songs").apply { mkdirs() }
        return List(count) { n ->
            val file = silentSong(File(folder, "song$n.wav"), seconds)
            Track("song$n", Uri.fromFile(file), "Song $n", "Artist", "Album", durationMs = seconds * 1_000L)
        }
    }

    @Test
    fun openingSongsForTheFirstTimeDoesNotCopyTheQueueToTheSystem() {
        connectNotificationController()
        val player = session.player
        var firstOpenings = 0
        player.addListener(object : Player.Listener {
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (reason == Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE) firstOpenings++
            }
        })

        player.setMediaItems(songs(150).map { it.toMediaItem() }, 0, 0L)
        player.prepare()
        waitUntil(PLAYER_STEP) { player.playbackState == Player.STATE_READY && firstOpenings > 0 }
        player.seekToNext()
        val openedBeforeSkip = firstOpenings
        waitUntil(PLAYER_STEP) { firstOpenings > openedBeforeSkip || player.currentMediaItemIndex == 1 }

        assertTrue("songs were opened for the first time", firstOpenings > 0)
        assertEquals("queue items copied to the system", 0, RecordingPlatformSession.largestQueue)
    }

    @Test
    fun systemControlsKeepEveryPlaybackCommand() {
        val controller = connectNotificationController()
        session.player.setMediaItems(songs(3).map { it.toMediaItem() }, 1, 0L)
        session.player.prepare()
        waitUntil(PLAYER_STEP) { controller.playbackState == Player.STATE_READY }

        listOf(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_GET_METADATA,
            Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
            Player.COMMAND_STOP,
        ).forEach { assertTrue("command $it", controller.isCommandAvailable(it)) }
        assertFalse(controller.isCommandAvailable(Player.COMMAND_GET_TIMELINE))
        // The notification still shows the current song.
        assertEquals("Song 1", controller.mediaMetadata.title)
    }

    /** What other apps have been told about playing since the last call. */
    private fun statesSaid() = RecordingPlatformSession.states.map { it.state }.also { RecordingPlatformSession.states.clear() }

    /** Lets [ms] of the player's time pass. */
    private fun play(ms: Int) = repeat(ms / 10) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
        Thread.sleep(2)
    }

    /**
     * Apps that follow the media controls (KDE Connect, watches, scrobblers) took the moment a
     * seek needs for a pause: a PC showed "now playing" on every seek, and the play button in
     * Android's media controls flashed.
     */
    @Test
    fun seekingDoesNotLookLikeAPauseToOtherApps() {
        val player = session.player
        player.setMediaItems(songs(2, seconds = 60).map { it.toMediaItem() }, 0, 0L)
        player.prepare()
        player.play()
        waitUntil(PLAYER_STEP) { player.currentPosition > 500 }
        statesSaid()

        player.seekTo(30_000)
        waitUntil(PLAYER_STEP) { player.currentPosition > 30_500 }

        assertTrue("the new position is announced", RecordingPlatformSession.states.any { it.position in 30_000L..30_500L })
        assertEquals("the music never seems to stop", setOf(PlaybackState.STATE_PLAYING), statesSaid().toSet())

        player.pause()
        play(100)
        assertEquals("a pause is still announced", PlaybackState.STATE_PAUSED, statesSaid().last())
        player.seekTo(10_000)
        play(100)
        assertEquals("seeking while paused stays paused", setOf(PlaybackState.STATE_PAUSED), statesSaid().toSet())
    }

    @Test
    fun skippingAnnouncesTheNextSongWithoutAPause() {
        val player = session.player
        player.setMediaItems(songs(2, seconds = 60).map { it.toMediaItem() }, 0, 0L)
        player.prepare()
        player.play()
        waitUntil(PLAYER_STEP) { player.currentPosition > 500 && RecordingPlatformSession.title == "Song 0" }
        statesSaid()

        player.seekToNext()
        waitUntil(PLAYER_STEP) { player.currentMediaItemIndex == 1 && player.currentPosition > 500 }

        assertEquals("Song 1", RecordingPlatformSession.title)
        assertEquals(setOf(PlaybackState.STATE_PLAYING), statesSaid().toSet())
    }

    /** The app's own play button and the widget do this too, see `PlayerWidgetTest.playStartsAFinishedQueueFromTheTop`. */
    @Test
    fun playStartsAFinishedQueueFromTheTop() {
        val controller = connectNotificationController()
        val player = session.player
        player.setMediaItems(songs(3).map { it.toMediaItem() })
        player.shuffleModeEnabled = true
        val order = player.currentTimeline.playOrder(shuffled = true)
        player.seekTo(order.last(), 3_900)
        player.prepare()
        player.play()
        waitUntil(PLAYER_STEP) { player.playbackState == Player.STATE_ENDED }
        assertEquals(order.last(), player.currentMediaItemIndex)

        controller.play()
        waitUntil(PLAYER_STEP) { player.playbackState == Player.STATE_READY }

        assertEquals(order.first(), player.currentMediaItemIndex)
        assertTrue(player.isPlaying)
    }

    /** However a song gets behind the last one, the play button plays it, rather than all songs again. */
    @Test
    fun aFinishedQueueGoesOnWithWhatIsAddedToIt() {
        val player = session.player
        val history = (app as PbmApplication).playbackHistory
        fun played() = history.visits.value.first().entryId
        fun current() = player.currentMediaItem!!.occurrenceId(player.currentMediaItemIndex)
        val ways = mapOf<String, Triple<SessionCommand, String, Bundle.() -> Unit>>(
            "a song from the library" to Triple(QueueCommands.add, "song2") { putAll(QueueCommands.addArgs(songs(3).takeLast(1), atFront = false)) },
            "the current song again" to Triple(QueueCommands.queueEntry, "song1") { putString(QueueCommands.ENTRY, current()) },
            "a played song" to Triple(QueueCommands.queueEntry, "song0") { putString(QueueCommands.ENTRY, played()) },
            "a selected played song" to Triple(QueueCommands.moveToEnd, "song0") { putStringArrayList(QueueCommands.ENTRIES, arrayListOf(played())) },
            "a played song dragged into the playlist" to Triple(QueueCommands.transfer, "song0") {
                putString(QueueCommands.ENTRY, played())
                putString(QueueCommands.SECTION, QueueSection.Playlist.name)
            },
        )
        for ((way, added) in ways) {
            val (command, song, args) = added
            player.setMediaItems(songs(2).map { it.toMediaItem() })
            history.clear()
            player.seekTo(1, 3_900)
            player.prepare()
            player.play()
            waitUntil(PLAYER_STEP) { player.playbackState == Player.STATE_ENDED && history.visits.value.size == 1 }

            assertTrue(service.get().manualQueue!!.run(command, Bundle().apply(args)))
            waitUntil(PLAYER_STEP) { player.playbackState == Player.STATE_READY }

            assertEquals(way, song, player.currentMediaItem?.mediaId)
            assertEquals(way, 0L, player.currentPosition)
            assertFalse("$way waits for the play button", player.isPlaying)
        }
    }

    /** Headsets, cars, the widget and the notification all come in this way; the app's own button sends a command. */
    @Test
    fun previousGoesBackToTheSongHeardLast() {
        val controller = connectNotificationController()
        val player = session.player
        val songs = songs(4)
        fun song() = player.currentMediaItem?.mediaId
        player.setMediaItems(songs.take(3).map { it.toMediaItem() }, 1, 0L)
        player.prepare()
        assertTrue(service.get().manualQueue!!.run(QueueCommands.add, QueueCommands.addArgs(songs.takeLast(1), atFront = true)))
        repeat(2) { player.seekToNext() }
        waitUntil(PLAYER_STEP) { controller.playbackState == Player.STATE_READY && controller.mediaMetadata.title == "Song 2" }

        player.seekTo(3_500)
        waitUntil(PLAYER_STEP) { controller.currentPosition == 3_500L }
        controller.seekToPrevious()
        waitUntil(PLAYER_STEP) { player.currentPosition == 0L }
        assertEquals("a song that has been playing starts over", "song2", song())

        controller.seekToPrevious()
        waitUntil(PLAYER_STEP) { song() == "song3" }
        controller.seekToPreviousMediaItem()
        waitUntil(PLAYER_STEP) { song() == "song1" }
        controller.seekToPrevious()
        waitUntil(PLAYER_STEP) { song() == "song0" }
        assertEquals("nothing was heard any more", emptyList<Any>(), (app as PbmApplication).playbackHistory.visits.value)
        controller.seekToPrevious()
        waitUntil(PLAYER_STEP) { controller.mediaMetadata.title == "Song 0" }
        assertEquals("there is nothing before it", "song0", song())
    }

    @Test
    fun rewindAndFastForwardMoveAsFarAsInTheApp() {
        val controller = connectNotificationController()
        session.player.setMediaItems(songs(1, seconds = 60).map { it.toMediaItem() }, 0, 30_000L)
        session.player.prepare()
        waitUntil(PLAYER_STEP) { controller.playbackState == Player.STATE_READY }

        controller.seekForward()
        waitUntil(PLAYER_STEP) { session.player.currentPosition == 40_000L }
        controller.seekBack()
        controller.seekBack()
        waitUntil(PLAYER_STEP) { session.player.currentPosition == 20_000L }
    }

    /** A song whose file comes from a slow place, such as a cloud drive. */
    private class SlowPlayer : SimpleBasePlayer(Looper.getMainLooper()) {
        var playing = STATE_READY
            set(value) {
                field = value
                invalidateState()
            }

        override fun getState(): State = State.Builder()
            .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
            .setPlaylist(listOf(MediaItemData.Builder("song").setMediaItem(MediaItem.fromUri("content://slow")).build()))
            .setPlayWhenReady(true, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(playing)
            .build()

        override fun handleRelease(): ListenableFuture<*> = Futures.immediateVoidFuture()
    }

    @Test
    fun aSongThatReallyHasToLoadSaysSo() {
        val slow = SlowPlayer()
        val steady = SteadyPlayer(slow, service.get().manualQueue!!)
        val session = MediaSession.Builder(app, steady).setId("slow").build()
        try {
            play(100)
            statesSaid()

            slow.playing = Player.STATE_BUFFERING
            play(900)
            assertFalse("a moment isn't worth mentioning", PlaybackState.STATE_BUFFERING in statesSaid())
            assertTrue(steady.isPlaying)
            play(200)
            assertEquals("a second is", PlaybackState.STATE_BUFFERING, statesSaid().last())
            assertFalse(steady.isPlaying)

            slow.playing = Player.STATE_READY
            play(50)
            assertEquals(PlaybackState.STATE_PLAYING, statesSaid().last())

            // Nothing was playing before: there is nothing to keep steady.
            slow.playing = Player.STATE_IDLE
            play(50)
            slow.playing = Player.STATE_BUFFERING
            play(50)
            assertEquals(PlaybackState.STATE_BUFFERING, statesSaid().last())
        } finally {
            session.release()
            steady.release()
        }
    }
}
