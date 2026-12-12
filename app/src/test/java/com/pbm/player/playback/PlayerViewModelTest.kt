package com.pbm.player.playback

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.media3.common.Player
import com.pbm.player.data.Track
import com.pbm.player.testing.startBindablePlaybackService
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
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
 * [PlayerViewModel] talking to the real [PlaybackService] through a real MediaController.
 * Nothing can be decoded under Robolectric, so only state that doesn't depend on playback
 * succeeding is checked.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlayerViewModelTest {

    private val app: Application = RuntimeEnvironment.getApplication()
    private lateinit var service: ServiceController<PlaybackService>
    private val viewModels = ViewModelStore()

    private val tracks = (0 until 5).map { n ->
        Track("content://test/song$n", Uri.parse("content://test/song$n"), "Song $n", "Artist", null, 180_000)
    }

    @Before
    fun setUp() {
        File(app.filesDir, "queue.json").delete()
        app.getSharedPreferences("playback", Context.MODE_PRIVATE).edit().clear().commit()
        service = startBindablePlaybackService(app)
    }

    @After
    fun tearDown() {
        viewModels.clear() // Releases the controller, as when the screen goes away.
        service.destroy()
    }

    private val servicePlayer: Player get() = service.get().sessions.single().player

    private fun newViewModel(): PlayerViewModel {
        val extras = MutableCreationExtras().apply { set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, app) }
        return ViewModelProvider(viewModels, PlayerViewModel.Factory, extras)[PlayerViewModel::class.java]
    }

    private fun waitUntil(condition: () -> Boolean) {
        repeat(300) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(10)
        }
        throw AssertionError("condition not met in time")
    }

    @Test
    fun commandsIssuedBeforeConnectingAreApplied() {
        val vm = newViewModel()
        // Not connected yet: these are queued.
        vm.toggleShuffle()
        vm.cycleRepeatMode()
        vm.playTracks(tracks, 3)
        waitUntil { service.get().sessions.isNotEmpty() && servicePlayer.mediaItemCount == tracks.size }
        assertTrue(servicePlayer.shuffleModeEnabled)
        assertEquals(Player.REPEAT_MODE_ALL, servicePlayer.repeatMode)
        assertEquals(tracks.map { it.id }, (0 until 5).map { servicePlayer.getMediaItemAt(it).mediaId })
    }

    @Test
    fun stateMirrorsThePlayer() {
        val vm = newViewModel()
        vm.playTracks(tracks, 2)
        waitUntil { vm.state.value.hasTrack }
        assertEquals("Song", vm.state.value.title?.substringBefore(' '))
        vm.cycleRepeatMode()
        vm.cycleRepeatMode()
        waitUntil { vm.state.value.repeatMode == RepeatMode.One }
        vm.toggleShuffle()
        waitUntil { vm.state.value.shuffleEnabled }
    }

    @Test
    fun playAllTurnsShuffleOffAndStartsAtTheFirstSong() {
        val vm = newViewModel()
        vm.toggleShuffle()
        vm.playAll(tracks)
        waitUntil { service.get().sessions.isNotEmpty() && servicePlayer.mediaItemCount == tracks.size }
        assertEquals(false, servicePlayer.shuffleModeEnabled)
        assertEquals(tracks.first().id, servicePlayer.getMediaItemAt(0).mediaId)
    }

    @Test
    fun shufflePlayTurnsShuffleOn() {
        val vm = newViewModel()
        vm.shufflePlay(tracks)
        waitUntil { service.get().sessions.isNotEmpty() && servicePlayer.mediaItemCount == tracks.size }
        assertTrue(servicePlayer.shuffleModeEnabled)
        waitUntil { vm.state.value.shuffleEnabled }
    }

    @Test
    fun skipDirectionFollowsNextAndPrevious() {
        val vm = newViewModel()
        vm.playTracks(tracks, 2)
        waitUntil { service.get().sessions.isNotEmpty() && servicePlayer.mediaItemCount == tracks.size }
        // Nothing can be decoded here, and the service skips songs that fail while playing:
        // stay paused at a known song so only the commands below move the queue.
        servicePlayer.playWhenReady = false
        servicePlayer.seekTo(2, 0L)
        waitUntil { vm.state.value.currentTrackId == tracks[2].id }
        vm.skipToNext()
        waitUntil { vm.state.value.currentTrackId == tracks[3].id }
        assertEquals(SkipDirection.Forward, vm.state.value.skipDirection)
        vm.skipToPrevious()
        waitUntil { vm.state.value.currentTrackId == tracks[2].id }
        assertEquals(SkipDirection.Backward, vm.state.value.skipDirection)
        vm.skipToNext()
        waitUntil { vm.state.value.currentTrackId == tracks[3].id }
        assertEquals(SkipDirection.Forward, vm.state.value.skipDirection)
    }
}
