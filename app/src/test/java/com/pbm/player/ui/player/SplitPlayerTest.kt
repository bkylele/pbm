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
    fun aReleaseSnapsToTheNearestRatioOrFullScreen() {
        val third = 1f / 3f
        assertEquals(0.5f, settle(0.45f), 0.0001f)
        assertEquals(0.5f, settle(0.56f), 0.0001f)
        // Player to queue 1:2 and 2:1.
        assertEquals(third, settle(0.38f), 0.0001f)
        assertEquals(2 * third, settle(0.62f), 0.0001f)
        // Near an edge, that side closes.
        assertEquals(0f, settle(0.12f), 0.0001f)
        assertEquals(1f, settle(0.9f), 0.0001f)
    }

    @Test
    fun aFlingMovesOneStopInItsDirection() {
        val third = 1f / 3f
        assertEquals(2 * third, settle(0.5f, velocity = 2f), 0.0001f)
        assertEquals(2 * third, settle(0.55f, velocity = 2f), 0.0001f)
        assertEquals(1f, settle(2 * third, velocity = 2f), 0.0001f)
        assertEquals(third, settle(0.5f, velocity = -2f), 0.0001f)
        assertEquals(0f, settle(third, velocity = -2f), 0.0001f)
        // From one side full screen, a fling back stops at the nearest ratio.
        assertEquals(2 * third, settle(0.95f, velocity = -2f), 0.0001f)
        assertEquals(third, settle(0.05f, velocity = 2f), 0.0001f)
    }

    @Test
    fun upNextOnlyBringsAHiddenQueueBack() = runBlocking(FrameClock()) {
        val state = PlayerSplitState(fraction = 1f, restoreFraction = 2f / 3f)
        assertFalse(state.isQueueVisible)
        state.showQueue()
        assertEquals(2f / 3f, state.fraction, 0.0001f)
        // Already visible: it stays where the user put it.
        state.showQueue()
        assertEquals(2f / 3f, state.fraction, 0.0001f)
        state.showQueueOnly()
        assertFalse(state.isPlayerVisible)
        state.showBoth()
        assertEquals(2f / 3f, state.fraction, 0.0001f)
        // Screen readers step between the ratios.
        state.enlargeQueue()
        assertEquals(0.5f, state.fraction, 0.0001f)
        state.enlargeQueue()
        assertEquals(1f / 3f, state.fraction, 0.0001f)
        state.enlargePlayer()
        assertEquals(0.5f, state.fraction, 0.0001f)
    }

    private fun settle(fraction: Float, velocity: Float = 0f) = splitSettleTarget(fraction, velocity, flingVelocity = 1f)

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
