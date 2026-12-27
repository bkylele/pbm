package com.pbm.player.ui.player.style

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableDoubleState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pbm.player.data.ArtworkSource
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.testing.NativeBuffersRule
import com.pbm.player.ui.player.NowPlayingArtwork
import com.pbm.player.ui.player.NowPlayingScreen
import com.pbm.player.ui.player.NowPlayingSeekBar
import com.pbm.player.ui.player.PlayerGestures
import com.pbm.player.ui.player.PlayerSplitState
import com.pbm.player.ui.player.style.StyleLab.bitmap
import com.pbm.player.ui.player.style.StyleLab.loadImages
import com.pbm.player.ui.theme.PbmTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** What moves with the music goes on moving when the song changes: nothing jumps from one frame to the next. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-hdpi")
class SongChangeTest {
    @get:Rule
    val compose = createComposeRule()

    private val covers = StyleLab.covers()

    @get:Rule
    val nativeBuffers = NativeBuffersRule()

    @Before
    fun stopTheClock() {
        // The motion has no end, so the clock has to be stopped before it starts.
        compose.mainClock.autoAdvance = false
    }

    private fun show(content: @Composable () -> Unit) = compose.setContent { PbmTheme(darkTheme = false, dynamicColor = false) { Surface { content() } } }

    private fun change(block: () -> Unit) = compose.runOnUiThread { Snapshot.withMutableSnapshot(block) }

    /** Song [index] without its picture, [at] this many seconds. */
    private fun song(index: Int, at: Int) = StyleLab.state(covers, index).copy(positionMs = at * 1_000L, currentArtwork = null, next = null, previous = null)

    @Composable
    private fun Artwork(state: com.pbm.player.playback.PlayerUiState, shape: CoverShape) = NowPlayingArtwork(
        state, PlayerGestures.Default, {}, Modifier.fillMaxWidth(),
        Modifier.padding(horizontal = 32.dp).aspectRatio(1f), style = PlayerStyle(shape),
    )

    /** The places of the pixels in the artwork that are colored like this, from 0 to 1 of its size. */
    private fun places(matches: (Int) -> Boolean): List<Pair<Float, Float>> = compose.onNodeWithContentDescription("Album artwork").bitmap().run {
        val pixels = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
        (0 until height step 2).flatMap { y -> (0 until width step 2).mapNotNull { x -> if (matches(pixels[y * width + x])) x / width.toFloat() to y / height.toFloat() else null } }
    }

    @Test
    fun theTurntablesArmLiftsOffWhereTheSongEnded() {
        var state by mutableStateOf(song(0, at = 198))
        show { Artwork(state, CoverShape.Vinyl) }
        compose.mainClock.advanceTimeBy(3_000)
        // Its metal has a color of its own.
        fun arm() = places { it == 0xFFD9DBE2.toInt() }.let { metal -> metal.map { it.first }.average() to metal.map { it.second }.average() }
        val end = arm()
        change { state = song(1, at = 0) }
        var last = end
        repeat(90) { frame ->
            compose.mainClock.advanceTimeByFrame()
            val now = arm()
            val moved = maxOf(abs(now.first - last.first), abs(now.second - last.second))
            assertTrue("frame $frame: the arm jumped by $moved", moved < 0.02)
            last = now
        }
        compose.mainClock.advanceTimeBy(2_000)
        assertTrue("it plays the start of the new song: $end to ${arm()}", arm().first - end.first > 0.03)
    }

    @Test
    fun aCassetteOnItsWayOutKeepsItsTape() {
        var state by mutableStateOf(song(0, at = 190))
        show { Artwork(state, CoverShape.Cassette) }
        compose.mainClock.advanceTimeBy(1_000)
        fun tape() = places { pixel ->
            abs(AndroidColor.red(pixel) - 0x5A) < 12 && abs(AndroidColor.green(pixel) - 0x42) < 12 && abs(AndroidColor.blue(pixel) - 0x38) < 12
        }
        fun onTheRight() = tape().let { all -> all.count { it.first > 0.5f } / all.size.toFloat() }
        assertTrue("most of the tape is on the right reel: ${onTheRight()}", onTheRight() > 0.6f)
        change { state = song(1, at = 0) }
        // It hardly moves in the first two frames, so its reels are still where they were.
        repeat(2) { frame ->
            compose.mainClock.advanceTimeByFrame()
            assertTrue("frame $frame: ${onTheRight()}", onTheRight() > 0.6f)
        }
        compose.mainClock.advanceTimeBy(2_000)
        assertTrue("the new one starts with it on the left: ${onTheRight()}", onTheRight() < 0.4f)
    }

    @Test
    fun theSeekBarsWavesRollOnIntoTheNextSong() {
        var state by mutableStateOf(song(0, at = 100))
        show { Box(Modifier.testTag("bar")) { NowPlayingSeekBar(state, { state.positionMs }, NoOpPlayerActions, false, SeekBarStyle.Squiggle) } }
        compose.mainClock.advanceTimeBy(3_000)
        // How high the waves are, left of the handle.
        fun waves() = compose.onNodeWithTag("bar").bitmap().run {
            val line = getPixel(width / 4, height - 1)
            val rows = (0 until height * 6 / 10).filter { y -> (width / 10 until width * 4 / 10).any { getPixel(it, y) != line } }
            rows.last() - rows.first()
        }
        val before = waves()
        change { state = song(1, at = 100) }
        repeat(5) { frame ->
            compose.mainClock.advanceTimeByFrame()
            assertEquals("frame $frame", before.toFloat(), waves().toFloat(), 2f)
        }
    }

    /** Also when skipping again before the last fade is over, and to a song without a picture. */
    @Test
    fun theBlurredBackgroundNeverJumps() {
        var artwork by mutableStateOf<ArtworkSource?>(ArtworkSource.ImageFile(covers[0]))
        show { PlayerBackdrop(PlayerBackground.BlurredCover, artwork, playing = false, Modifier.size(80.dp).testTag("backdrop")) }
        fun color() = compose.onNodeWithTag("backdrop").bitmap().run {
            val pixels = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
            listOf(AndroidColor::red, AndroidColor::green, AndroidColor::blue).map { part -> pixels.map { part(it) }.average() }
        }
        var last = color()
        fun advance(frames: Int, what: String) = repeat(frames) { frame ->
            // Pictures load on other threads.
            if (frame < 5) Thread.sleep(30)
            compose.mainClock.advanceTimeByFrame()
            val now = color()
            val step = now.zip(last) { a, b -> abs(a - b) }.max()
            assertTrue("$what, frame $frame: changed by $step", step < 9.0)
            last = now
        }
        advance(70, "first picture")
        for (cover in listOf(3, 1, 4)) {
            change { artwork = ArtworkSource.ImageFile(covers[cover]) }
            advance(20, "skipping on to $cover")
        }
        change { artwork = null }
        advance(70, "no picture")
    }

    /** In a wide window the details are beside the cover: on the right, or on the left when reading from right to left. */
    @Test
    @Config(qualifiers = "w891dp-h411dp-land-hdpi")
    fun theVeilIsWhereTheDetailsAre() {
        var direction by mutableStateOf(LayoutDirection.Ltr)
        show {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                NowPlayingScreen(StyleLab.state(covers, 1, playing = false), NoOpPlayerActions, onCollapse = {}, style = PlayerStyle(background = PlayerBackground.BlurredCover))
            }
        }
        // How far the background is from the plain, light surface at the bottom left and right.
        fun colorful() = compose.onRoot().bitmap().run {
            fun distance(x: Int) = getPixel(x, height - 6).let { 3 * 255 - AndroidColor.red(it) - AndroidColor.green(it) - AndroidColor.blue(it) }
            distance(6) to distance(width - 7)
        }
        compose.loadImages(compose.onRoot())
        compose.mainClock.advanceTimeBy(1_500)
        val (left, right) = colorful()
        assertTrue("details on the right: $left, $right", left > right + 40)
        change { direction = LayoutDirection.Rtl }
        compose.mainClock.advanceTimeBy(500)
        val (mirroredLeft, mirroredRight) = colorful()
        assertTrue("details on the left: $mirroredLeft, $mirroredRight", mirroredRight > mirroredLeft + 40)
    }

    /** Beside the player the background moves; behind a queue in full screen it would only use the battery. */
    @Test
    @Config(qualifiers = "w900dp-h800dp-hdpi")
    fun nothingMovesBehindAFullScreenQueue() {
        // Play clocks are the only ones to count in fractions with this precision.
        var ticks = 0
        val observer = Snapshot.registerGlobalWriteObserver { if (it is MutableDoubleState) ticks++ }
        try {
            var split by mutableStateOf(PlayerSplitState(0.5f))
            show {
                NowPlayingScreen(
                    StyleLab.state(covers, 0), NoOpPlayerActions, onCollapse = {},
                    style = PlayerStyle(CoverShape.Vinyl, seekBar = SeekBarStyle.Squiggle, background = PlayerBackground.Aurora),
                    splitQueue = {}, splitState = split,
                )
            }
            compose.mainClock.advanceTimeBy(1_000)
            assertTrue("moving beside the queue", ticks > 100)
            change { split = PlayerSplitState(0f) }
            compose.mainClock.advanceTimeBy(5_000)
            ticks = 0
            compose.mainClock.advanceTimeBy(1_000)
            assertEquals("still moving behind the queue", 0, ticks)
        } finally {
            observer.dispose()
        }
    }
}
