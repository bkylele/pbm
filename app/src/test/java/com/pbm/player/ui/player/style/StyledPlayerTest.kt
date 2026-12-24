package com.pbm.player.ui.player.style

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.playback.SkipDirection
import com.pbm.player.ui.player.NOW_PLAYING_COVER_TAG
import com.pbm.player.ui.player.NowPlayingArtwork
import com.pbm.player.ui.player.NowPlayingScreen
import com.pbm.player.ui.player.PlayerGestureAction
import com.pbm.player.ui.player.PlayerGestures
import com.pbm.player.ui.player.RecompositionCounter
import com.pbm.player.ui.player.style.StyleLab.bitmap
import com.pbm.player.ui.player.style.StyleLab.loadImages
import com.pbm.player.ui.theme.PbmTheme
import java.nio.ByteBuffer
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

/** Now Playing in its other styles: swipes work the same, and all the motion costs no recomposition. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-hdpi")
class StyledPlayerTest {
    @get:Rule
    val compose = createComposeRule()
    private val counter = RecompositionCounter()

    @Before
    fun loadNativeBufferClassesOnTheMainThread() {
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(ByteBuffer.allocate(16))
    }

    @After
    fun tearDown() = counter.uninstall()

    @Test
    fun aSwipeSkipsInEveryAnimationAndTheNextCoverComesToRestInPlace() {
        val covers = StyleLab.covers()
        var animation by mutableStateOf(SkipAnimation.Slide)
        var song by mutableStateOf(0 to SkipDirection.Forward)
        val calls = mutableListOf<PlayerGestureAction>()
        compose.setContent {
            PbmTheme {
                key(animation) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 60.dp)) {
                        NowPlayingArtwork(
                            StyleLab.state(covers, song.first, song.second), PlayerGestures.Default,
                            onAction = {
                                calls += it
                                if (it == PlayerGestureAction.Next) song = song.first + 1 to SkipDirection.Forward
                                if (it == PlayerGestureAction.Previous) song = song.first - 1 to SkipDirection.Backward
                            },
                            modifier = Modifier.fillMaxWidth(),
                            coverModifier = Modifier.padding(horizontal = 32.dp).aspectRatio(1f),
                            positionMs = { 0L },
                            style = PlayerStyle(skip = animation),
                        )
                    }
                }
            }
        }
        val artwork = compose.onNodeWithContentDescription("Album artwork")
        fun place() = compose.onNodeWithTag(NOW_PLAYING_COVER_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        for (next in SkipAnimation.entries) {
            animation = next
            calls.clear()
            compose.waitForIdle()
            val rest = place()
            fun assertAtRest(what: String) = place().let {
                assertEquals("$next, $what", rest.left, it.left, 1f)
                assertEquals("$next, $what", rest.top, it.top, 1f)
                assertEquals("$next, $what", rest.width, it.width, 1f)
            }
            artwork.performTouchInput { swipeLeft(durationMillis = 100) }
            assertAtRest("after next")
            artwork.performTouchInput { swipeRight(durationMillis = 100) }
            assertAtRest("after previous")
            assertEquals("$next", listOf(PlayerGestureAction.Next, PlayerGestureAction.Previous), calls)

            // Pulled a little and let go slowly: it springs back.
            artwork.performTouchInput {
                down(center)
                repeat(10) { moveBy(Offset(-width * 0.02f, 0f), delayMillis = 60) }
            }
            val pulled = place()
            assertTrue("$next follows the finger: $rest, $pulled", pulled != rest)
            artwork.performTouchInput { advanceEventTime(400); up() }
            assertAtRest("after letting go")
            assertEquals("$next", 2, calls.size)
        }
    }

    /** The covers on both sides leave with the others when the song changes, they don't vanish at once. */
    @Test
    fun coversAtTheSidesStayInViewWhileTheyMoveAway() {
        val covers = StyleLab.covers()
        var animation by mutableStateOf(SkipAnimation.Carousel)
        var state by mutableStateOf(StyleLab.state(covers, 0))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PbmTheme(darkTheme = false, dynamicColor = false) {
                key(animation) {
                    Surface(Modifier.fillMaxWidth()) {
                        NowPlayingArtwork(
                            state, PlayerGestures.Default, {}, Modifier.fillMaxWidth(),
                            Modifier.padding(horizontal = 64.dp).aspectRatio(1f), style = PlayerStyle(CoverShape.Circle, animation),
                        )
                    }
                }
            }
        }
        val artwork = compose.onNodeWithContentDescription("Album artwork")
        for (next in listOf(SkipAnimation.Carousel, SkipAnimation.CoverFlow, SkipAnimation.Jukebox)) {
            compose.runOnUiThread { Snapshot.withMutableSnapshot { animation = next; state = StyleLab.state(covers, 0) } }
            compose.loadImages(compose.onRoot())
            compose.mainClock.advanceTimeBy(2_000)
            for ((song, direction) in listOf(1 to SkipDirection.Forward, 0 to SkipDirection.Backward)) {
                // The side the covers move to, close to the screen's edge.
                fun coverAtTheSide() = artwork.bitmap().run {
                    val x = if (direction == SkipDirection.Forward) 6 else width - 7
                    (height / 3 until height * 9 / 10).count { getPixel(x, it) != getPixel(x, 1) }
                }
                val before = coverAtTheSide()
                assertTrue("$next: a cover at the side", before > 20)
                compose.runOnUiThread { Snapshot.withMutableSnapshot { state = StyleLab.state(covers, song, direction) } }
                repeat(4) { frame ->
                    compose.mainClock.advanceTimeByFrame()
                    assertTrue("$next to song $song, frame $frame: ${coverAtTheSide()} of $before", coverAtTheSide() > before / 2)
                }
                compose.mainClock.advanceTimeBy(2_000)
            }
        }
    }

    /** With the swipes turned off the covers can't be dragged, but the songs beside them still show. */
    @Test
    fun coversShowTheirNeighborsWhenSwipesDoSomethingElse() {
        val covers = StyleLab.covers()
        val calls = mutableListOf<PlayerGestureAction>()
        val noSwipes = PlayerGestures(artworkSwipeLeft = PlayerGestureAction.SeekForwardTenSeconds, artworkSwipeRight = PlayerGestureAction.None)
        compose.setContent {
            PbmTheme {
                Box(Modifier.fillMaxWidth()) {
                    NowPlayingArtwork(
                        StyleLab.state(covers, 0), noSwipes, { calls += it }, Modifier.fillMaxWidth(),
                        Modifier.padding(horizontal = 60.dp).aspectRatio(1f), style = PlayerStyle(skip = SkipAnimation.Carousel),
                    )
                }
            }
        }
        compose.loadImages(compose.onRoot())
        val artwork = compose.onNodeWithContentDescription("Album artwork")
        val picture = artwork.bitmap()
        for (x in listOf(4, picture.width - 5)) {
            assertTrue("a neighbor's cover at $x", picture.getPixel(x, picture.height / 2) != picture.getPixel(x, 2))
        }
        artwork.performTouchInput { swipeRight(durationMillis = 100) }
        assertEquals(emptyList<PlayerGestureAction>(), calls)
        artwork.performTouchInput { swipeLeft(durationMillis = 100) }
        assertEquals(listOf(PlayerGestureAction.SeekForwardTenSeconds), calls)
    }

    /**
     * Five seconds of playback at 60 frames a second, in styles that all move. (What may
     * recompose, once a second: the elapsed time and the slider's value; see
     * PositionTickRecompositionTest.)
     */
    @Test
    fun movingStylesRecomposeNothingWhilePlaying() {
        val covers = StyleLab.covers()
        var style by mutableStateOf(PlayerStyle())
        val position = mutableLongStateOf(10_000L)
        compose.setContent {
            PbmTheme { Surface { NowPlayingScreen(StyleLab.state(covers, 0), NoOpPlayerActions, onCollapse = {}, positionMs = { position.longValue }, style = style) } }
        }
        val styles = listOf(
            PlayerStyle(CoverShape.Vinyl, SkipAnimation.Jukebox, SeekBarStyle.Squiggle, PlayerBackground.Aurora),
            PlayerStyle(CoverShape.WavySquare, SkipAnimation.CardDeck, SeekBarStyle.Waveform, PlayerBackground.BlurredCover),
            PlayerStyle(CoverShape.Cassette, SkipAnimation.Carousel, SeekBarStyle.Liquid, PlayerBackground.Gradient),
            PlayerStyle(CoverShape.Sleeve, SkipAnimation.Cube, SeekBarStyle.GuitarString, PlayerBackground.Aurora),
        )
        compose.mainClock.autoAdvance = false
        for (next in styles) {
            compose.runOnUiThread { Snapshot.withMutableSnapshot { style = next } }
            compose.loadImages(compose.onRoot())
            compose.mainClock.advanceTimeBy(1_500)
            counter.install()
            counter.reset()
            repeat(10) {
                Snapshot.withMutableSnapshot { position.longValue += 500 }
                repeat(31) { compose.mainClock.advanceTimeByFrame() }
            }
            counter.uninstall()
            println("$next, 5 s: total=${counter.total()} StyledSeekTrack=${count("style.StyledSeekTrack")} SeekSlider=${count("SeekSlider")}")
            for (name in listOf("NowPlayingScreen", "NowPlayingArtwork", "TurntableArm", "SeekBar", "style.StyledCover", "style.PlayerBackdrop")) {
                assertEquals("$next: $name", 0, count(name))
            }
            for (file in listOf("StyledCover.kt", "CoverLayer.kt", "PlayerBackdrop.kt", "PlayClock.kt")) {
                assertEquals("$next: $file", 0, counter.countInFile(file))
            }
            assertTrue("$next: ${count("style.StyledSeekTrack")}", count("style.StyledSeekTrack") <= 5)
        }
    }

    @Test
    fun draggingACoverRecomposesNothing() {
        val covers = StyleLab.covers()
        var animation by mutableStateOf(SkipAnimation.Slide)
        compose.setContent {
            PbmTheme { key(animation) { NowPlayingScreen(StyleLab.state(covers, 0, playing = false), NoOpPlayerActions, onCollapse = {}, style = PlayerStyle(skip = animation)) } }
        }
        val artwork = compose.onNodeWithContentDescription("Album artwork")
        for (next in SkipAnimation.entries) {
            animation = next
            // Pictures and their colors load on other threads; one arriving during the drag would count.
            compose.loadImages(compose.onRoot())
            compose.waitForIdle()
            artwork.performTouchInput { down(center); moveBy(Offset(-60f, 0f)) }
            compose.waitForIdle()
            counter.install()
            counter.reset()
            repeat(30) { artwork.performTouchInput { moveBy(Offset(-6f, 0f)) } }
            compose.waitForIdle()
            counter.uninstall()
            assertEquals("$next\n${counter.summary()}", 0, counter.total())
            artwork.performTouchInput { cancel() }
            compose.waitForIdle()
        }
    }

    private fun count(name: String) = counter.count("com.pbm.player.ui.player.$name")
}
