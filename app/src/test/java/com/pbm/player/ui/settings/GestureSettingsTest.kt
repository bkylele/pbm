package com.pbm.player.ui.settings

import androidx.compose.runtime.getValue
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
