package com.pbm.player.ui.player

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.QueueEntry
import com.pbm.player.ui.theme.PbmTheme
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The unfolded player's divider handle, parked at a screen edge while one pane is full screen. */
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

    @Test
    fun aHandleParkedAtTheEdgeLeavesTheQueueRowsBesideItTappable() {
        val state = PlayerUiState(currentTrackId = "now", currentEntryId = "now", title = "Now", upcomingContext = rows)
        val split = PlayerSplitState(fraction = 0f)
        compose.setContent {
            PbmTheme {
                NowPlayingScreen(
                    state, actions, onCollapse = {},
                    splitQueue = { QueueSheet(state, actions, embedded = true, containerColor = Color.Transparent, onDismiss = null) },
                    splitState = split,
                )
            }
        }
        val handle = compose.onNodeWithTag(SPLIT_DIVIDER_TAG).fetchSemanticsNode().boundsInRoot
        val y = handle.center.y
        // The queue row level with the handle, tapped on its artwork near the screen's left edge.
        val row = rows.first { entry ->
            compose.onAllNodesWithText(entry.title).fetchSemanticsNodes().any { y in it.boundsInRoot.top..it.boundsInRoot.bottom }
        }
        val x = with(compose.density) { 20.dp.toPx() }
        compose.onRoot().performTouchInput { click(Offset(x, y)) }
        compose.waitForIdle()
        assertEquals(listOf(row.entryId), played)
        assertEquals(0f, split.fraction)

        // The handle still answers right at the edge: a tap there brings the player back.
        compose.onRoot().performTouchInput { click(Offset(with(compose.density) { 4.dp.toPx() }, y)) }
        compose.waitForIdle()
        assertEquals(0.5f, split.fraction)
        assertEquals(listOf(row.entryId), played)
    }
}
