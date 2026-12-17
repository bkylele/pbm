package com.pbm.player.playback

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.ListenableFuture
import com.pbm.player.data.Track
import com.pbm.player.testing.silentSong
import com.pbm.player.testing.startBindablePlaybackService
import com.pbm.player.ui.settings.SettingsPreferences
import java.io.File
import java.time.Duration
import org.junit.After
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

/**
 * Swiping the app from recent apps stops playback unless the user opted to keep it playing.
 *
 * Media3's default only stops the service when nothing is playing in the foreground, so the
 * tests get the service into that state first: real (silent) audio, playing, with a notification
 * controller connected so the service is in the foreground.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CloseFromRecentsTest {

    private val app: Application = RuntimeEnvironment.getApplication()
    private lateinit var service: ServiceController<PlaybackService>
    private var notificationController: ListenableFuture<MediaController>? = null

    @Before
    fun setUp() {
        File(app.filesDir, "queue.json").delete()
        app.getSharedPreferences("playback", Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().commit()
        service = startBindablePlaybackService(app)
    }

    @After
    fun tearDown() {
        notificationController?.let(MediaController::releaseFuture)
        service.destroy()
    }

    private fun waitUntil(condition: () -> Boolean) {
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            if (condition()) return
            Thread.sleep(5)
        }
        throw AssertionError("condition not met in time")
    }

    /** Plays silent songs with the service in the foreground, as when music is on in the background. */
    private fun startPlayingInTheForeground(): Player {
        val anyController = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            app.packageName, 0, 0, 0, 0, true, Bundle.EMPTY, true,
        )
        val session = service.get().onGetSession(anyController)!!
        // A real controller binding registers the session with the service.
        service.get().addSession(session)
        val future = MediaController.Builder(app, session.token)
            .setConnectionHints(Bundle().apply { putBoolean(MediaController.KEY_MEDIA_NOTIFICATION_CONTROLLER_FLAG, true) })
            .buildAsync()
        notificationController = future
        waitUntil { future.isDone }

        val folder = File(app.cacheDir, "songs").apply { mkdirs() }
        val tracks = List(2) { n ->
            Track("song$n", Uri.fromFile(silentSong(File(folder, "song$n.wav"))), "Song $n", "Artist", "Album", durationMs = 4_000)
        }
        val player = session.player
        player.setMediaItems(tracks.map { it.toMediaItem() }, 0, 0L)
        player.prepare()
        player.play()
        waitUntil { player.isPlaying }
        markServiceInForeground()
        assertTrue(service.get().isPlaybackOngoing)
        return player
    }

    /**
     * Robolectric never completes Media3's own foreground start, which needs a posted
     * notification, so set the flag its `isPlaybackOngoing` reads.
     */
    private fun markServiceInForeground() {
        val manager = MediaSessionService::class.java.getDeclaredMethod("getMediaNotificationManager")
            .apply { isAccessible = true }.invoke(service.get())!!
        manager.javaClass.getDeclaredField("startedInForeground").apply { isAccessible = true }.setBoolean(manager, true)
    }

    @Test
    fun closingFromRecentsStopsPlaybackByDefault() {
        val player = startPlayingInTheForeground()

        service.get().onTaskRemoved(Intent())
        shadowOf(Looper.getMainLooper()).idle()

        assertFalse(player.playWhenReady)
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
    }

    @Test
    fun closingFromRecentsKeepsPlayingWhenTheSettingIsOn() {
        SettingsPreferences(app).apply { write(read().copy(keepPlayingWhenClosed = true)) }
        val player = startPlayingInTheForeground()

        service.get().onTaskRemoved(Intent())
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(player.playWhenReady)
        assertFalse(shadowOf(service.get()).isStoppedBySelf)
    }
}
