package com.pbm.player.playback

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.ListenableFuture
import com.pbm.player.data.Track
import com.pbm.player.testing.startBindablePlaybackService
import java.io.File
import java.io.RandomAccessFile
import java.time.Duration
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

/** Records what Media3 copies into the platform media session's queue instead of sending it. */
@Implements(android.media.session.MediaSession::class)
class RecordingPlatformSession {
    @Implementation
    protected fun setQueue(queue: List<android.media.session.MediaSession.QueueItem>?) {
        largestQueue = maxOf(largestQueue, queue?.size ?: 0)
    }

    companion object {
        @JvmStatic var largestQueue = 0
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
@Config(sdk = [36], shadows = [RecordingPlatformSession::class])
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
        service = startBindablePlaybackService(app)
    }

    @After
    fun tearDown() {
        notificationController?.let(MediaController::releaseFuture)
        service.destroy()
    }

    private val session: MediaSession by lazy {
        val anyController = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            app.packageName, 0, 0, 0, 0, true, Bundle.EMPTY, true,
        )
        service.get().onGetSession(anyController)!!
    }

    /** Runs main-thread work and lets the player's own threads (and fake clock) move on. */
    private fun waitUntil(condition: () -> Boolean) {
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            if (condition()) return
            Thread.sleep(5)
        }
        throw AssertionError("condition not met in time")
    }

    /** Connects a controller the way Media3's notification manager does. */
    private fun connectNotificationController(): MediaController {
        val future = MediaController.Builder(app, session.token)
            .setConnectionHints(Bundle().apply { putBoolean(MediaController.KEY_MEDIA_NOTIFICATION_CONTROLLER_FLAG, true) })
            .buildAsync()
        notificationController = future
        waitUntil { future.isDone }
        return future.get()
    }

    /** Four seconds of 8 kHz silence: longer than the player's preload target, like a real song. */
    private fun silentSong(file: File): File {
        val samples = 8_000 * 4
        RandomAccessFile(file, "rw").use { out ->
            fun int32(v: Int) = out.write(byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte()))
            fun int16(v: Int) = out.write(byteArrayOf(v.toByte(), (v shr 8).toByte()))
            out.writeBytes("RIFF"); int32(36 + samples); out.writeBytes("WAVE")
            out.writeBytes("fmt "); int32(16); int16(1); int16(1); int32(8_000); int32(8_000); int16(1); int16(8)
            out.writeBytes("data"); int32(samples); out.write(ByteArray(samples) { 0x80.toByte() })
        }
        return file
    }

    private fun songs(count: Int): List<Track> {
        val folder = File(app.cacheDir, "songs").apply { mkdirs() }
        return List(count) { n ->
            val file = silentSong(File(folder, "song$n.wav"))
            Track("song$n", Uri.fromFile(file), "Song $n", "Artist", "Album", durationMs = 4_000)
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
        waitUntil { player.playbackState == Player.STATE_READY && firstOpenings > 0 }
        player.seekToNext()
        val openedBeforeSkip = firstOpenings
        waitUntil { firstOpenings > openedBeforeSkip || player.currentMediaItemIndex == 1 }

        assertTrue("songs were opened for the first time", firstOpenings > 0)
        assertEquals("queue items copied to the system", 0, RecordingPlatformSession.largestQueue)
    }

    @Test
    fun systemControlsKeepEveryPlaybackCommand() {
        val controller = connectNotificationController()
        session.player.setMediaItems(songs(3).map { it.toMediaItem() }, 1, 0L)
        session.player.prepare()
        waitUntil { controller.playbackState == Player.STATE_READY }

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
}
