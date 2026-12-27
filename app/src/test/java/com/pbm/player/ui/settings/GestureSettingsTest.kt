package com.pbm.player.ui.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onFirst
import com.pbm.player.ui.player.PlayerGestures
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.pbm.player.ui.player.PlayerGestureAction
import com.pbm.player.ui.theme.PbmTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class GestureSettingsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun eachGestureOffersOnlyWhatDoesSomethingWhereItIsMade() {
        compose.setContent { PbmTheme { GestureSettingsScreen(PlayerGestures.Default, {}, {}) } }
        val all = listOf(
            "None", "Play / pause", "Next track", "Previous track", "Open album", "Open artist", "Open Now Playing", "Close Now Playing",
            "Add to end of queue", "Play next", "Seek back 10 seconds", "Seek forward 10 seconds", "Add to or remove from favorites",
        )
        val queue = setOf("Add to end of queue", "Play next")
        val player = all - queue - "Open Now Playing"
        val mini = all - queue - "Close Now Playing"
        val songRow = all - "Close Now Playing"
        val offered = mapOf(
            "Artwork · tap" to player, "Artwork · double tap" to player, "Artwork · press and hold" to player,
            "Artwork · swipe left" to player, "Artwork · swipe right" to player, "Now Playing · swipe down" to player,
            "Mini player · swipe left" to mini, "Mini player · swipe right" to mini, "Mini player · swipe up" to mini,
            "Song row · swipe left" to songRow, "Song row · swipe right" to songRow,
            "Queue row · swipe left" to all, "Queue row · swipe right" to all,
        )
        for ((gesture, expected) in offered) {
            compose.onNode(hasScrollAction() and !hasAnyAncestor(isPopup())).performScrollToNode(hasText(gesture))
            compose.onNodeWithText(gesture).performClick()
            val items = compose.onAllNodes(hasAnyAncestor(isPopup()) and hasClickAction()).fetchSemanticsNodes()
            assertEquals(gesture, expected, items.map { node -> node.config[SemanticsProperties.Text].joinToString { it.text } })
            compose.onAllNodes(hasAnyAncestor(isPopup()) and hasClickAction()).onFirst().performClick() // Closes the menu.
        }
    }

    /** Saved by an older PBM, or restored from its backup. */
    @Test
    fun aStoredActionThatIsNoLongerOfferedIsStillReadAndShown() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putString("artwork_tap", "QueueBack").commit()
        val gestures = SettingsPreferences(context).read().gestures
        assertEquals(PlayerGestureAction.QueueBack, gestures.artworkTap)
        compose.setContent { PbmTheme { GestureSettingsScreen(gestures, {}, {}) } }
        compose.onNodeWithText("Artwork · tap").assert(hasText("Add to end of queue"))
    }

    @Test
    fun savesIndependentQueueSwipeActionsAndOffersBothSeekDirections() {
        val context = RuntimeEnvironment.getApplication()
        val preferences = SettingsPreferences(context)
        var settings by mutableStateOf(preferences.read())
        assertEquals(PlayerGestureAction.QueueBack, settings.gestures.queueSwipeLeft)
        assertEquals(PlayerGestureAction.QueueFront, settings.gestures.queueSwipeRight)

        compose.setContent {
            PbmTheme {
                GestureSettingsScreen(
                    settings.gestures,
                    onChange = { gestures ->
                        settings = settings.copy(gestures = gestures)
                        preferences.write(settings)
                    },
                    onBack = {},
                )
            }
        }

        fun select(gesture: String, action: String) {
            compose.onNode(hasScrollAction()).performScrollToNode(hasText(gesture))
            compose.onNodeWithText(gesture).performClick()
            compose.onNodeWithText(action).performScrollTo().performClick()
        }

        select("Queue row · swipe left", "Seek forward 10 seconds")
        select("Queue row · swipe right", "Seek back 10 seconds")
        val stored = SettingsPreferences(context).read().gestures
        assertEquals(PlayerGestureAction.SeekForwardTenSeconds, stored.queueSwipeLeft)
        assertEquals(PlayerGestureAction.SeekBackTenSeconds, stored.queueSwipeRight)
        assertEquals(PlayerGestureAction.QueueBack, stored.listSwipeLeft)
        assertEquals(PlayerGestureAction.QueueFront, stored.listSwipeRight)
    }
}
