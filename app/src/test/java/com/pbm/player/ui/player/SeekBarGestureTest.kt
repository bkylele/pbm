package com.pbm.player.ui.player

import android.net.Uri
import android.os.Looper
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.media3.common.Player
import com.pbm.player.data.Track
import com.pbm.player.playback.PlayerViewModel
import com.pbm.player.playback.toMediaItem
import com.pbm.player.testing.silentSong
import com.pbm.player.testing.startBindablePlaybackService
import com.pbm.player.ui.player.style.LiveWaveform
import com.pbm.player.ui.player.style.SeekBarStyle
import com.pbm.player.ui.player.style.StyleLab
import com.pbm.player.ui.theme.PbmTheme
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class SeekBarGestureTest {

    @get:Rule
    val compose = createComposeRule()

    private val slider get() = compose.onNodeWithContentDescription("Seek bar")
    private fun previewPosition() = slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current

    @Test
    fun traditionalSeekingJumpsToTheTappedPositionByDefault() {
        val seeks = mutableListOf<Long>()
        compose.setContent { PbmTheme { SeekBar({ 30_000L }, 120_000L, { seeks += it }) } }

        slider.performTouchInput { click(center) }
        compose.waitForIdle()

        assertTrue(seeks.single() in 59_000L..61_000L)
    }

    @Test
    fun relativeSeekingClampsThePreviewAndCancelsWithoutSeeking() {
        val seeks = mutableListOf<Long>()
        compose.setContent { PbmTheme { SeekBar({ 30_000L }, 120_000L, { seeks += it }, relativeSeeking = true) } }

        slider.performTouchInput {
            down(Offset(width * 0.9f, centerY))
            moveTo(Offset(width * 0.4f, centerY))
        }
        assertEquals(0f, previewPosition(), 0f)
        slider.performTouchInput { cancel() }
        assertEquals(30_000f, previewPosition(), 0f)
        assertTrue(seeks.isEmpty())

        slider.performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(75_000f)) }
        compose.waitForIdle()
        assertEquals(listOf(75_000L), seeks)
    }

    /** The other styles draw their own track and handle; tapping, dragging and TalkBack work as before. */
    @Test
    fun everyStyleSeeksTheSameWay() {
        val seeks = mutableListOf<Long>()
        var style by mutableStateOf(SeekBarStyle.Standard)
        var relative by mutableStateOf(false)
        compose.setContent {
            PbmTheme {
                key(style, relative) {
                    SeekBar({ 30_000L }, 120_000L, { seeks += it }, relativeSeeking = relative, style = style, playing = true, waveform = LiveWaveform(StyleLab.waveform))
                }
            }
        }
        for (next in SeekBarStyle.entries) {
            style = next
            relative = false
            compose.waitForIdle()
            seeks.clear()
            assertEquals("$next", 30_000f, previewPosition(), 0f)
            slider.performTouchInput { click(center) }
            slider.performTouchInput {
                down(center)
                moveBy(Offset(width * 0.1f, 0f))
                moveTo(Offset(width.toFloat(), centerY))
                up()
            }
            slider.performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(75_000f)) }
            compose.waitForIdle()
            assertEquals("$next", 3, seeks.size)
            assertTrue("$next: $seeks", seeks[0] in 59_000L..61_000L)
            assertTrue("$next: $seeks", seeks[1] >= 118_000L)
            assertEquals("$next", 75_000L, seeks[2])

            relative = true
            compose.waitForIdle()
            seeks.clear()
            val seekWidth = slider.fetchSemanticsNode().layoutInfo.width
            slider.performTouchInput { click(Offset(width * 0.9f, centerY)) }
            slider.performTouchInput {
                down(Offset(width * 0.3f, centerY))
                moveBy(Offset(seekWidth * 0.25f, 0f))
                up()
            }
            compose.waitForIdle()
            assertTrue("$next, relative: $seeks", seeks.single() in 59_000L..61_000L)
        }
    }

    @Test
    fun relativeSeekUsesDragDistanceAndOnlySeeksExoPlayerAfterRelease() {
        val app = RuntimeEnvironment.getApplication()
        val service = startBindablePlaybackService(app)
        val viewModels = ViewModelStore()
        val file = File.createTempFile("relative-seek", ".wav", app.cacheDir)
        try {
            silentSong(file)
            val track = Track("relative-seek", Uri.fromFile(file), "Relative seek", durationMs = 4_000)
            val extras = MutableCreationExtras().apply { set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, app) }
            val viewModel = ViewModelProvider(viewModels, PlayerViewModel.Factory, extras)[PlayerViewModel::class.java]
            compose.setContent {
                val state by viewModel.state.collectAsState()
                PbmTheme { NowPlayingScreen(state, viewModel, onCollapse = {}, relativeSeeking = true) }
            }
            waitForPlayback { service.get().sessions.isNotEmpty() }
            val player = service.get().sessions.single().player
            player.playWhenReady = false
            player.setMediaItem(track.toMediaItem(), 2_000)
            player.prepare()
            waitForPlayback {
                player.playbackState == Player.STATE_READY && viewModel.state.value.durationMs == 4_000L
            }

            slider.performTouchInput { click(Offset(width * 0.9f, centerY)) }
            assertEquals(2_000f, previewPosition(), 0f)
            assertEquals(2_000L, player.currentPosition)

            // Material expands the slider's accessibility bounds beyond its rendered width.
            val seekWidth = slider.fetchSemanticsNode().layoutInfo.width
            slider.performTouchInput {
                down(Offset(width * 0.9f, centerY))
                moveBy(Offset(-seekWidth * 0.4f, 0f))
            }
            assertEquals(400f, previewPosition(), 10f)
            assertEquals(2_000L, player.currentPosition)
            slider.performTouchInput { up() }

            waitForPlayback { player.currentPosition in 390L..410L }
        } finally {
            viewModels.clear()
            service.destroy()
            file.delete()
        }
    }

    private fun waitForPlayback(condition: () -> Boolean) {
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            condition()
        }
    }
}
