package com.pbm.player.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.ui.theme.PbmTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Whatever shape the window has, Now Playing does the same things. */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class) // performCustomAccessibilityActionWithLabel
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w900dp-h900dp-xxhdpi")
class PlayerLayoutsTest {

    @get:Rule
    val compose = createComposeRule()

    private enum class Window(val size: DpSize) {
        Phone(DpSize(411.dp, 891.dp)),
        Landscape(DpSize(891.dp, 411.dp)),
        Unfolded(DpSize(690.dp, 841.dp)),
        Tabletop(DpSize(891.dp, 560.dp)),
    }

    private val calls = mutableListOf<String>()
    private val seeks = mutableListOf<Long>()

    private val actions = object : PlayerActions by NoOpPlayerActions {
        override fun togglePlayPause() { calls += "playPause" }
        override fun skipToNext() { calls += "next" }
        override fun skipToPrevious() { calls += "previous" }
        override fun toggleFavorite() { calls += "favorite" }
        override fun seekTo(positionMs: Long) { seeks += positionMs }
    }

    private val state = PlayerUiState(
        currentTrackId = "1", title = "Song", artist = "Artist", isPlaying = true, positionMs = 1_000, durationMs = 200_000,
    )

    private var window by mutableStateOf(Window.Phone)
    private var showArtwork by mutableStateOf(true)

    private fun show() = compose.setContent {
        key(window, showArtwork) {
            PbmTheme { Box(Modifier.size(window.size)) { Player() } }
        }
    }

    @Composable
    private fun Player() {
        val middle = with(LocalDensity.current) { 280.dp.roundToPx() }
        val queue: (@Composable (@Composable RowScope.() -> Unit) -> Unit)? =
            if (window == Window.Unfolded) { { Text("Queue pane") } } else null
        NowPlayingScreen(
            state, actions, onCollapse = { calls += "collapse" },
            showArtwork = showArtwork,
            tabletopFold = if (window == Window.Tabletop) IntRect(0, middle, Int.MAX_VALUE, middle) else null,
            splitQueue = queue,
        )
    }

    private fun expect(what: String, vararg expected: String) {
        compose.waitForIdle()
        assertEquals("$window: $what", expected.toList(), calls)
        calls.clear()
    }

    @Test
    fun everyLayoutPlaysSkipsSeeksHeartsAndCloses() {
        show()
        for (next in Window.entries) {
            window = next
            compose.waitForIdle()
            val tabletopButtons = compose.onAllNodesWithContentDescription("Seek back 10 seconds").fetchSemanticsNodes()
            assertEquals("$next shows its own layout", next == Window.Tabletop, tabletopButtons.isNotEmpty())
            if (next == Window.Unfolded) compose.onNodeWithText("Queue pane").assertExists()

            val artwork = compose.onNodeWithContentDescription("Album artwork")
            artwork.performTouchInput { click() }
            // Past the double-tap timeout.
            compose.mainClock.advanceTimeBy(1_000)
            expect("a tap", "playPause")
            artwork.performTouchInput { swipeLeft() }
            expect("a swipe left", "next")
            compose.mainClock.advanceTimeBy(3_000)
            artwork.performTouchInput { swipeRight() }
            expect("a swipe right", "previous")
            compose.mainClock.advanceTimeBy(3_000)

            seeks.clear()
            compose.onNodeWithContentDescription("Seek bar").performTouchInput { click(center) }
            compose.waitForIdle()
            assertTrue("$next: $seeks", seeks.single() in 90_000L..110_000L)

            compose.onNodeWithContentDescription("Add to favorites").performClick()
            expect("the heart", "favorite")

            if (next == Window.Tabletop) {
                compose.onNodeWithContentDescription("Collapse player").performClick()
                expect("the close button", "collapse")
            } else {
                compose.onNodeWithText("Now playing").performCustomAccessibilityActionWithLabel("Collapse player")
                expect("closing with a screen reader", "collapse")
                compose.onNodeWithText("Now playing").performTouchInput { swipeDown(endY = top + 600.dp.toPx()) }
                expect("a swipe down", "collapse")
            }
        }
    }

    /** With no cover to tap or swipe, playing and skipping need buttons, even though they are off by default. */
    @Test
    fun everyLayoutWithoutArtworkHasButtonsToPlayAndSkip() {
        showArtwork = false
        show()
        for (next in Window.entries) {
            window = next
            compose.waitForIdle()
            compose.onAllNodesWithContentDescription("Album artwork").fetchSemanticsNodes().let { assertEquals("$next", 0, it.size) }
            for (button in listOf("Previous track", "Pause", "Next track")) compose.onNodeWithContentDescription(button).performClick()
            expect("the buttons", "previous", "playPause", "next")
        }
    }
}
