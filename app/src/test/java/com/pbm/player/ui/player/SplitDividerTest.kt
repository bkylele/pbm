package com.pbm.player.ui.player

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.QueueEntry
import com.pbm.player.ui.theme.PbmTheme
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The unfolded player with one pane full screen: the edges are free, a button at the top brings both back. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w690dp-h841dp-xxhdpi")
class SplitDividerTest {

    @get:Rule
    val compose = createComposeRule()

    /**
     * Robolectric's native graphics looks up its java.nio buffer classes on first use; if that is
     * on the thread that frees discarded drawings, the test process aborts. Look them up here
     * first, on the main thread (see ScreenRenderTest).
     */
    @Before
    fun loadNativeBufferClassesOnTheMainThread() {
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(ByteBuffer.allocate(16))
    }

    private val rows = List(20) { QueueEntry("context:$it", "track:$it", "Song $it", null) }
    private val played = mutableListOf<String>()
    private val actions = object : PlayerActions by NoOpPlayerActions {
        override fun skipToQueueEntry(entryId: String) { played += entryId }
    }

    private val state = PlayerUiState(currentTrackId = "now", currentEntryId = "now", title = "Now", upcomingContext = rows)
    private val button get() = compose.onNodeWithContentDescription("Show player and queue")
    private val divider get() = compose.onNodeWithTag(SPLIT_DIVIDER_TAG)

    private fun show(split: () -> PlayerSplitState) = compose.setContent {
        PbmTheme {
            NowPlayingScreen(
                state, actions, onCollapse = {},
                splitQueue = { header ->
                    QueueSheet(state, actions, embedded = true, containerColor = Color.Transparent, headerActions = header, onDismiss = null)
                },
                splitState = split(),
            )
        }
    }

    @Test
    fun aFullScreenQueueGetsTheWholeEdge() {
        val split = PlayerSplitState(fraction = 0f)
        show { split }
        divider.assertDoesNotExist()
        // The queue row at half height, where the handle is while both sides show, tapped right at
        // the left edge of the screen and a little beside it.
        val y = compose.onRoot().fetchSemanticsNode().boundsInRoot.center.y
        val row = rows.first { entry ->
            compose.onAllNodesWithText(entry.title).fetchSemanticsNodes().any { y in it.boundsInRoot.top..it.boundsInRoot.bottom }
        }
        for (x in listOf(4.dp, 20.dp)) {
            compose.onRoot().performTouchInput { click(Offset(x.toPx(), y)) }
            compose.waitForIdle()
        }
        assertEquals(listOf(row.entryId, row.entryId), played)
        assertEquals(0f, split.fraction)
    }

    @Test
    fun theButtonBringsThePlayerBackAtTheLastRatio() {
        val split = PlayerSplitState(fraction = 0f, restoreFraction = 2f / 3f)
        show { split }
        button.assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(2f / 3f, split.fraction)
        button.assertDoesNotExist()
        divider.assertIsDisplayed()
    }

    @Test
    fun theButtonBringsTheQueueBackAtTheLastRatio() {
        val split = PlayerSplitState(fraction = 1f, restoreFraction = 1f / 3f)
        show { split }
        divider.assertDoesNotExist()
        compose.onNodeWithTag(QUEUE_LIST_TAG).assertDoesNotExist()
        button.assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(1f / 3f, split.fraction)
        button.assertDoesNotExist()
        compose.onNodeWithTag(QUEUE_LIST_TAG).assertIsDisplayed()
    }

    @Test
    fun theButtonIsAtTheTopAwayFromTheEdges() {
        var split by mutableStateOf(PlayerSplitState(fraction = 1f))
        show { split }
        val screen = compose.onRoot().getBoundsInRoot()
        fun assertAtTheTop() {
            val bounds = button.assertIsDisplayed().getBoundsInRoot()
            assertTrue("$bounds", bounds.top < 24.dp && bounds.left > screen.right / 2 && bounds.right <= screen.right)
        }
        assertAtTheTop()
        split = PlayerSplitState(fraction = 0f)
        assertAtTheTop()
    }

    @Test
    fun aHandleHeldAtTheEdgeCanStillBeDraggedBack() {
        val split = PlayerSplitState()
        show { split }
        compose.mainClock.autoAdvance = false
        val width = compose.onRoot().fetchSemanticsNode().size.width
        divider.performTouchInput { down(center) }
        divider.performTouchInput { repeat(10) { moveBy(Offset(width / 10f, 0f)) } }
        compose.mainClock.advanceTimeBy(500)
        assertEquals(1f, split.fraction)
        // Still held: the handle stays under the finger, and nothing else offers itself yet.
        divider.assertIsDisplayed()
        button.assertDoesNotExist()
        divider.performTouchInput { repeat(10) { moveBy(Offset(-width / 20f, 0f)); advanceEventTime(100) } }
        divider.performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(0.5f, split.fraction)

        // Let go at the edge, it makes way for the button.
        divider.performTouchInput { swipe(center, center + Offset(width / 2f, 0f), 1_000) }
        compose.waitForIdle()
        assertEquals(1f, split.fraction)
        divider.assertDoesNotExist()
        button.assertIsDisplayed()
    }

    @Test
    fun selectingSongsKeepsTheHeaderForTheSelection() {
        val split = PlayerSplitState(fraction = 0f)
        show { split }
        compose.onNodeWithText("Song 0").performTouchInput { longClick() }
        compose.onNodeWithText("1 selected").assertIsDisplayed()
        button.assertDoesNotExist()
        compose.onNodeWithContentDescription("Cancel selection").performClick()
        button.assertIsDisplayed()
    }
}
