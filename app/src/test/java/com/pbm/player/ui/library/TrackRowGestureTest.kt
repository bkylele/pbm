package com.pbm.player.ui.library

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import com.pbm.player.data.Track
import com.pbm.player.ui.player.PlayerGestureAction
import com.pbm.player.ui.theme.PbmTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    fun songRowsCoverTheirCornersInDarkModeWhileRestingAndSwiping() {
        var surface = 0
        var selectedSurface = 0
        compose.setContent {
            PbmTheme(darkTheme = true, dynamicColor = false) {
                surface = MaterialTheme.colorScheme.surface.toArgb()
                selectedSurface = MaterialTheme.colorScheme.secondaryContainer.toArgb()
                Column {
                    TrackRow(
                        track = Track("1", Uri.EMPTY, "Song", "Artist", "Album", 1000),
                        isCurrent = false,
                        onClick = {},
                        onSwipe = {},
                    )
                    TrackRow(
                        track = Track("2", Uri.EMPTY, "Selected song", "Artist", "Album", 1000),
                        isCurrent = false,
                        onClick = {},
                        selected = true,
                        onSwipe = {},
                    )
                }
            }
        }
        val row = compose.onNodeWithText("Song")
        val selected = compose.onNodeWithText("Selected song")
        val resting = compose.onRoot().captureToImage().asAndroidBitmap()
        val boundary = row.fetchSemanticsNode().boundsInRoot.bottom.toInt()
        assertEquals(surface, resting.getPixel(0, boundary - 1))
        assertEquals(selectedSurface, resting.getPixel(0, boundary))

        row.performTouchInput {
            down(center)
            moveBy(Offset(width * 0.15f, 0f), delayMillis = 200)
        }
        val movingLeft = row.fetchSemanticsNode().boundsInRoot.left.toInt()
        assertTrue(movingLeft > 0)
        val swiping = compose.onRoot().captureToImage().asAndroidBitmap()
        assertEquals(surface, swiping.getPixel(movingLeft, boundary - 1))
        row.performTouchInput { cancel() }
    }

    @Test
    fun horizontalSwipesInvokeTheirActions() {
        val calls = mutableListOf<PlayerGestureAction>()
        compose.setContent {
            PbmTheme {
                TrackRow(
                    track = Track("1", Uri.EMPTY, "Song", "Artist", "Album", 1000),
                    isCurrent = false,
                    onClick = {},
                    onSwipe = { calls += it },
                    swipeLeftAction = PlayerGestureAction.QueueBack,
                    swipeRightAction = PlayerGestureAction.QueueFront,
                )
            }
        }
        val row = compose.onNodeWithText("Song")
        row.performTouchInput { swipeLeft() }
        row.performTouchInput { swipeRight() }
        compose.waitForIdle()

        assertEquals(listOf(PlayerGestureAction.QueueBack, PlayerGestureAction.QueueFront), calls)
    }

    @OptIn(ExperimentalTestApi::class) // performCustomAccessibilityActionWithLabel
    @Test
    fun screenReadersCanDoWhatTheSwipesDoExceptWhileSelecting() {
        val calls = mutableListOf<PlayerGestureAction>()
        var selecting by mutableStateOf(false)
        var right by mutableStateOf(PlayerGestureAction.ShowAlbum)
        compose.setContent {
            PbmTheme {
                TrackRow(
                    track = Track("1", Uri.EMPTY, "Song", "Artist", "Album", 1000),
                    isCurrent = false,
                    onClick = {},
                    onSwipe = { calls += it },
                    swipeLeftAction = PlayerGestureAction.QueueBack,
                    swipeRightAction = right,
                    selectionMode = selecting,
                )
            }
        }
        val row = compose.onNodeWithText("Song")
        row.performCustomAccessibilityActionWithLabel("Add to end of queue")
        row.performCustomAccessibilityActionWithLabel("Open album")
        compose.runOnIdle { assertEquals(listOf(PlayerGestureAction.QueueBack, PlayerGestureAction.ShowAlbum), calls) }

        right = PlayerGestureAction.None
        compose.waitForIdle()
        val labels = row.fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label }
        assertEquals(listOf("Add to end of queue"), labels)

        selecting = true
        row.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.CustomActions))
    }

    @Test
    fun aSwipeRevealsTheActionUnderTheNameSettingsGiveIt() {
        compose.setContent {
            PbmTheme {
                TrackRow(
                    track = Track("1", Uri.EMPTY, "Song", "Artist", "Album", 1000),
                    isCurrent = false,
                    onClick = {},
                    onSwipe = {},
                    swipeLeftAction = PlayerGestureAction.OpenPlayer,
                    swipeRightAction = PlayerGestureAction.ShowAlbum,
                )
            }
        }
        val row = compose.onNodeWithText("Song")
        row.performTouchInput {
            down(center)
            moveBy(Offset(width * 0.4f, 0f), delayMillis = 200)
        }
        compose.onNodeWithText("Open album").assertIsDisplayed()
        row.performTouchInput { moveBy(Offset(-width * 0.8f, 0f), delayMillis = 200) }
        compose.onNodeWithText("Open Now Playing").assertIsDisplayed()
        row.performTouchInput { cancel() }
    }
}
