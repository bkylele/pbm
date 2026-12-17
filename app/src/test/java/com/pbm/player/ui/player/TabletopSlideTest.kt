package com.pbm.player.ui.player

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.playback.PlayerUiState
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

/** Tabletop Now Playing while the screen slides in or out. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w891dp-h560dp-land-xxhdpi")
class TabletopSlideTest {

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

    @Test
    fun thePanesKeepTheirSizesWhileTheScreenSlides() {
        var slide by mutableIntStateOf(0)
        compose.setContent {
            val fold = with(LocalDensity.current) { IntRect(0, 248.dp.roundToPx(), 891.dp.roundToPx(), 260.dp.roundToPx()) }
            PbmTheme {
                // Like the navigation's slide: the whole screen moves down, then back up to rest.
                Box(Modifier.offset { IntOffset(0, slide) }) {
                    NowPlayingScreen(
                        PlayerUiState(currentTrackId = "1", title = "Song", isPlaying = true),
                        NoOpPlayerActions, onCollapse = {},
                        tabletopFold = fold,
                    )
                }
            }
        }
        val artwork = compose.onNodeWithContentDescription("Album artwork")
        val atRest = artwork.fetchSemanticsNode().boundsInRoot

        compose.runOnIdle { slide = with(compose.density) { 120.dp.roundToPx() } }
        compose.waitForIdle()
        val sliding = artwork.fetchSemanticsNode().boundsInRoot
        assertEquals("The upper pane keeps its height mid-slide", atRest.height, sliding.height, 0.5f)
        assertEquals("It only moves with the screen", atRest.top + with(compose.density) { 120.dp.toPx() }, sliding.top, 0.5f)
    }
}
