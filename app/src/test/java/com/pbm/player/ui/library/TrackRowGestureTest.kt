package com.pbm.player.ui.library

import android.net.Uri
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import com.pbm.player.data.Track
import com.pbm.player.ui.theme.PbmTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class TrackRowGestureTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun horizontalSwipesInvokeTheirActions() {
        val calls = mutableListOf<String>()
        compose.setContent {
            PbmTheme {
                TrackRow(
                    track = Track("1", Uri.EMPTY, "Song", "Artist", "Album", 1000),
                    isCurrent = false,
                    onClick = {},
                    onSwipeLeft = { calls += "left" },
                    onSwipeRight = { calls += "right" },
                )
            }
        }
        val row = compose.onNodeWithText("Song")
        row.performTouchInput { swipeLeft() }
        row.performTouchInput { swipeRight() }
        compose.waitForIdle()

        assertEquals(listOf("left", "right"), calls)
    }
}
