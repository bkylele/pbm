package com.pbm.player.ui.player

import android.content.res.Configuration
import android.graphics.Rect
import androidx.compose.ui.unit.IntRect
import androidx.window.layout.FoldingFeature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TabletopFoldTest {
    @Test
    fun usesTheReportedHingeOnlyWhenHalfOpenedInLandscape() {
        val hinge = TestFold(Rect(0, 640, 1_800, 660))
        assertEquals(
            IntRect(0, 640, 1_800, 660),
            tabletopFoldBounds(Configuration.ORIENTATION_LANDSCAPE, listOf(hinge)),
        )
        assertNull(tabletopFoldBounds(Configuration.ORIENTATION_PORTRAIT, listOf(hinge)))
        assertNull(tabletopFoldBounds(Configuration.ORIENTATION_LANDSCAPE, listOf(hinge.copy(state = FoldingFeature.State.FLAT))))
        assertNull(tabletopFoldBounds(Configuration.ORIENTATION_LANDSCAPE, emptyList()))
    }

    @Test
    fun acceptsACreaseWithNoGapAndIgnoresVerticalFolds() {
        val crease = TestFold(Rect(0, 640, 1_800, 640))
        val vertical = TestFold(Rect(900, 0, 900, 1_300), orientation = FoldingFeature.Orientation.VERTICAL)
        assertNull(tabletopFoldBounds(Configuration.ORIENTATION_LANDSCAPE, listOf(vertical)))
        assertEquals(
            IntRect(0, 640, 1_800, 640),
            tabletopFoldBounds(Configuration.ORIENTATION_LANDSCAPE, listOf(vertical, crease)),
        )
    }

    private data class TestFold(
        override val bounds: Rect,
        override val state: FoldingFeature.State = FoldingFeature.State.HALF_OPENED,
        override val orientation: FoldingFeature.Orientation = FoldingFeature.Orientation.HORIZONTAL,
    ) : FoldingFeature {
        override val isSeparating get() = state == FoldingFeature.State.HALF_OPENED
        override val occlusionType get() = if (bounds.isEmpty) FoldingFeature.OcclusionType.NONE else FoldingFeature.OcclusionType.FULL
    }
}
