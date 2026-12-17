package com.pbm.player.ui.player

import android.graphics.Rect
import androidx.compose.runtime.MonotonicFrameClock
import androidx.window.layout.FoldingFeature
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** When the player and queue sit side by side, and where the divider comes to rest. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SplitPlayerTest {

    @Test
    fun unfoldedPortraitAndBookPostureSplitButPhonesAndLandscapeDoNot() {
        // Galaxy Z Fold inner screen held upright.
        assertTrue(isSplitPlayerWindow(690, 841, emptyList()))
        // Pixel Fold inner screen is wider than tall; its vertical hinge marks book posture.
        assertTrue(isSplitPlayerWindow(841, 701, listOf(TestFold(FoldingFeature.Orientation.VERTICAL))))
        // Folded (cover screen), a regular phone, and a narrow split-screen window.
        assertFalse(isSplitPlayerWindow(344, 882, emptyList()))
        assertFalse(isSplitPlayerWindow(411, 891, emptyList()))
        assertFalse(isSplitPlayerWindow(599, 900, emptyList()))
        // Landscape keeps its own layouts: artwork beside controls, or tabletop.
        assertFalse(isSplitPlayerWindow(841, 690, emptyList()))
        assertFalse(isSplitPlayerWindow(841, 690, listOf(TestFold(FoldingFeature.Orientation.HORIZONTAL))))
    }

    @Test
    fun aSlowReleaseKeepsThePositionWithinThePaneMinimums() {
        val min = 0.4f
        assertEquals(0.45f, settle(0.45f, minPane = min), 0.0001f)
        // Narrower than a pane's minimum but not yet half of it: back to the minimum.
        assertEquals(0.4f, settle(0.3f, minPane = min), 0.0001f)
        assertEquals(0.6f, settle(0.7f, minPane = min), 0.0001f)
        // Past half the minimum, the pane closes.
        assertEquals(0f, settle(0.19f, minPane = min), 0.0001f)
        assertEquals(1f, settle(0.81f, minPane = min), 0.0001f)
    }

    @Test
    fun aFlingGoesToTheNextStopInItsDirection() {
        // From side by side: a fling closes the pane it moves toward.
        assertEquals(1f, settle(0.55f, velocity = 2f, restore = 0.5f), 0.0001f)
        assertEquals(0f, settle(0.45f, velocity = -2f, restore = 0.5f), 0.0001f)
        // From one pane full screen: a fling back stops at the last side-by-side position.
        assertEquals(0.55f, settle(0.1f, velocity = 2f, restore = 0.55f), 0.0001f)
        assertEquals(0.55f, settle(0.9f, velocity = -2f, restore = 0.55f), 0.0001f)
    }

    @Test
    fun upNextOnlyBringsAHiddenQueueBack() = runBlocking(FrameClock()) {
        val state = PlayerSplitState(fraction = 1f, restoreFraction = 0.42f)
        assertFalse(state.isQueueVisible)
        state.showQueue()
        assertEquals(0.42f, state.fraction, 0.0001f)
        // Already visible: it stays where the user put it.
        state.showQueue()
        assertEquals(0.42f, state.fraction, 0.0001f)
        state.showQueueOnly()
        assertFalse(state.isPlayerVisible)
        state.showBoth()
        assertEquals(0.42f, state.fraction, 0.0001f)
    }

    private fun settle(fraction: Float, velocity: Float = 0f, minPane: Float = 0.4f, restore: Float = 0.5f) =
        splitSettleTarget(fraction, velocity, minPane, restore, flingVelocity = 1f)

    /** Animations need frames; this one hands out 60 fps frames as fast as they're asked for. */
    private class FrameClock : MonotonicFrameClock {
        private var nanos = 0L
        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
            nanos += 16_666_667L
            return onFrame(nanos)
        }
    }

    private data class TestFold(override val orientation: FoldingFeature.Orientation) : FoldingFeature {
        override val bounds = if (orientation == FoldingFeature.Orientation.VERTICAL) Rect(1_100, 0, 1_100, 1_840) else Rect(0, 900, 2_208, 900)
        override val state = FoldingFeature.State.FLAT
        override val isSeparating = false
        override val occlusionType = FoldingFeature.OcclusionType.NONE
    }
}
