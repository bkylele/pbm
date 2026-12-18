package com.pbm.player.ui.player

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.QueueEntry
import com.pbm.player.ui.theme.PbmTheme
import java.nio.ByteBuffer
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * While a song plays, the position changes twice a second and the seek bar glides every frame.
 * Only what shows the position may recompose, and the seek bar's slider at most once a second.
 * Each test plays 5 s: 10 position updates, 31 frames apart.
 *
 * Measured with the old code (the position in PlayerUiState, the slider set every frame), per
 * 5 s: NowPlayingArtwork, NowPlayingScreen, PlayerControlsRow, QueueSheet, QueueRow and
 * MiniPlayer 10 each; SeekBar 300 and Material's SliderImpl 299 (60 a second); 8,317 composable
 * runs in all on Now Playing, 7,517 for a seek bar alone.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class PositionTickRecompositionTest {
    @get:Rule
    val compose = createComposeRule()
    private val counter = RecompositionCounter()

    /** See ScreenRenderTest: look up native graphics' buffer classes on the main thread first. */
    @Before
    fun loadNativeBufferClassesOnTheMainThread() {
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(ByteBuffer.allocate(16))
    }

    @After
    fun tearDown() = counter.uninstall()

    private val entries = List(30) { QueueEntry("context:$it", "t$it", "Song $it", "Artist") }
    private val state = PlayerUiState(
        currentTrackId = "t0", currentEntryId = "e0", title = "Song", artist = "Artist",
        isPlaying = true, positionMs = 10_000, durationMs = 200_000,
        next = entries[0], upcomingContext = entries,
        playbackHistory = entries.take(3).map { it.copy(entryId = "history:${it.entryId}") },
    )

    /** The position as PlayerViewModel.position delivers it. */
    private val position = mutableLongStateOf(state.positionMs)

    /** Plays [ticks] position updates of 500 ms, frame by frame, counting what recomposes. */
    private fun play(ticks: Int = 10, onFrame: (tick: Int, frame: Int) -> Unit = { _, _ -> }) {
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        counter.install()
        counter.reset()
        repeat(ticks) { tick ->
            Snapshot.withMutableSnapshot { position.longValue += 500 }
            repeat(FRAMES_PER_TICK) { frame ->
                compose.mainClock.advanceTimeByFrame()
                onFrame(tick, frame)
            }
        }
        counter.uninstall()
    }

    private fun count(name: String) = counter.count("com.pbm.player.ui.player.$name")

    @Test
    fun onNowPlayingOnlyTheSeekBarFollowsThePosition() {
        compose.setContent {
            PbmTheme { NowPlayingScreen(state, NoOpPlayerActions, onCollapse = {}, positionMs = { position.longValue }) }
        }
        play()
        println(
            "Now Playing, 5 s: NowPlayingArtwork=${count("NowPlayingArtwork")} NowPlayingScreen=${count("NowPlayingScreen")} " +
                "PlayerControlsRow=${count("PlayerControlsRow")} SeekBar=${count("SeekBar")} SeekSlider=${count("SeekSlider")} " +
                "SeekTimes=${count("SeekTimes")} SliderImpl=${counter.count("androidx.compose.material3.SliderImpl")} " +
                "total=${counter.total()}\n${counter.summary()}",
        )
        for (name in listOf("NowPlayingScreen", "NowPlayingPlayer", "NowPlayingArtwork", "TrackInfo", "PlayerControlsRow", "SeekBar")) {
            assertEquals(name, 0, count(name))
        }
        // Once a second: the elapsed time and the slider's own value (for TalkBack).
        assertTrue(count("SeekTimes") <= 5)
        assertTrue(count("SeekSlider") <= 5)
        assertTrue(counter.count("androidx.compose.material3.SliderImpl") <= 5)
        assertEquals(
            15_000f,
            compose.onNodeWithContentDescription("Seek bar").fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current,
        )
    }

    @Test
    fun theUnfoldedQueueIgnoresThePosition() {
        compose.setContent {
            PbmTheme {
                NowPlayingScreen(
                    state, NoOpPlayerActions, onCollapse = {}, positionMs = { position.longValue },
                    splitQueue = { QueueSheet(state, NoOpPlayerActions, embedded = true, onDismiss = null) },
                )
            }
        }
        play()
        println("Unfolded queue, 5 s: QueueSheet=${count("QueueSheet")} QueueRow=${count("QueueRow")} total=${counter.total()}\n${counter.summary()}")
        assertEquals(0, count("QueueSheet"))
        assertEquals(0, count("QueueRow"))
        assertEquals(0, counter.countInFile("QueueSheet.kt"))
    }

    @Test
    fun theMiniPlayerDrawsItsProgressWithoutRecomposing() {
        compose.setContent { PbmTheme { MiniPlayer(state, NoOpPlayerActions, onClick = {}, positionMs = { position.longValue }) } }
        val progress = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        fun shown() = progress.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        assertEquals(0.05f, shown(), 0.001f)
        play()
        println("Mini player, 5 s: MiniPlayer=${count("MiniPlayer")} total=${counter.total()}\n${counter.summary()}")
        assertEquals(0, counter.countInFile("MiniPlayer.kt"))
        assertEquals(0.075f, shown(), 0.001f)
    }

    @Test
    fun theSeekBarGlidesEveryFrameButItsSliderMovesOnceASecond() {
        var colors = Pair(Color.Unspecified, Color.Unspecified)
        position.longValue = 2_000
        compose.setContent {
            PbmTheme(dynamicColor = false) {
                colors = MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.secondaryContainer
                SeekBar({ position.longValue }, durationMs = 10_000, onSeek = {})
            }
        }
        val slider = compose.onNodeWithContentDescription("Seek bar")
        val thumbs = mutableListOf<Float>()
        play(ticks = 4) { tick, frame ->
            // The last tick's frames, while the bar glides from 3.5 s to 4 s.
            if (tick == 3 && frame % 3 == 0) {
                val bounds = slider.fetchSemanticsNode().boundsInRoot
                val (gap, thumbOnly) = with(compose.density) { 6.dp.toPx() to 14.dp.roundToPx() }
                val bar = SeekBarPixels(compose.onRoot().captureToImage().asAndroidBitmap(), bounds.center.y.toInt(), thumbOnly, colors)
                // The thumb sits in its gap in the track, wherever the glide has got to.
                assertEquals("gap before the thumb", gap, bar.thumbStart - bar.activeEnd, 3f)
                assertEquals("gap after the thumb", gap, bar.inactiveStart - bar.thumbEnd, 3f)
                thumbs += (bar.thumbStart + bar.thumbEnd) / 2
            }
        }
        println(
            "Seek bar, 2 s: SeekBar=${count("SeekBar")} SeekSlider=${count("SeekSlider")} SeekTimes=${count("SeekTimes")} " +
                "SliderImpl=${counter.count("androidx.compose.material3.SliderImpl")} total=${counter.total()} thumbs=$thumbs",
        )
        assertTrue("the thumb glides: $thumbs", thumbs.zipWithNext().all { (a, b) -> b > a } && thumbs.size >= 8)
        assertEquals(0, count("SeekBar"))
        assertTrue(count("SeekSlider") <= 2)
        assertTrue(counter.count("androidx.compose.material3.SliderImpl") <= 2)
    }

    /**
     * Where the seek bar's parts are drawn along its middle row [y]: active track, thumb,
     * inactive track. [thumbOnly] px above the middle, past the track, only the thumb is drawn.
     */
    private class SeekBarPixels(bitmap: Bitmap, y: Int, thumbOnly: Int, colors: Pair<Color, Color>) {
        val activeEnd: Float
        val thumbStart: Float
        val thumbEnd: Float
        val inactiveStart: Float

        init {
            val (primary, inactive) = colors.first.toArgb() to colors.second.toArgb()
            fun Int.near(color: Int) = listOf(16, 8, 0).all { shift -> abs((this shr shift and 0xff) - (color shr shift and 0xff)) < 24 }
            val row = IntArray(bitmap.width) { bitmap.getPixel(it, y) }
            val thumbRow = IntArray(bitmap.width) { bitmap.getPixel(it, y - thumbOnly) }
            val thumb = thumbRow.indices.filter { thumbRow[it].near(primary) }
            thumbStart = thumb.first().toFloat()
            thumbEnd = thumb.last() + 1f
            activeEnd = row.indices.last { it < thumbStart && row[it].near(primary) } + 1f
            inactiveStart = row.indices.first { it > thumbEnd && row[it].near(inactive) }.toFloat()
        }
    }

    private companion object {
        const val FRAMES_PER_TICK = 31
    }
}
