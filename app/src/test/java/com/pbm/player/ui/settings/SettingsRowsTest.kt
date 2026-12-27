package com.pbm.player.ui.settings

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.pbm.player.ui.player.PlayerGestureAction.None
import com.pbm.player.ui.player.PlayerGestures
import com.pbm.player.ui.theme.PbmTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Operating a row of the settings changes what it names, and nothing else. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class SettingsRowsTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = RuntimeEnvironment.getApplication()
    private val store = SettingsPreferences(context)

    private fun tap(row: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(row))
        compose.onNodeWithText(row).performClick()
    }

    @Test
    fun everyGestureRowWritesItsOwnField() {
        val default = PlayerGestures.Default
        val rows = listOf(
            Triple("Artwork · tap", "artwork_tap", default.copy(artworkTap = None)),
            Triple("Artwork · double tap", "artwork_double_tap", default.copy(artworkDoubleTap = None)),
            Triple("Artwork · press and hold", "artwork_long_press", default.copy(artworkLongPress = None)),
            Triple("Artwork · swipe left", "artwork_swipe_left", default.copy(artworkSwipeLeft = None)),
            Triple("Artwork · swipe right", "artwork_swipe_right", default.copy(artworkSwipeRight = None)),
            Triple("Now Playing · swipe down", "now_playing_swipe_down", default.copy(nowPlayingSwipeDown = None)),
            Triple("Mini player · swipe left", "mini_swipe_left", default.copy(miniPlayerSwipeLeft = None)),
            Triple("Mini player · swipe right", "mini_swipe_right", default.copy(miniPlayerSwipeRight = None)),
            Triple("Mini player · swipe up", "mini_swipe_up", default.copy(miniPlayerSwipeUp = None)),
            Triple("Song row · swipe left", "list_swipe_left", default.copy(listSwipeLeft = None)),
            Triple("Song row · swipe right", "list_swipe_right", default.copy(listSwipeRight = None)),
            Triple("Queue row · swipe left", "queue_swipe_left", default.copy(queueSwipeLeft = None)),
            Triple("Queue row · swipe right", "queue_swipe_right", default.copy(queueSwipeRight = None)),
        )
        assertEquals("a gesture without a line here", GestureSettings.map { it.key }, rows.map { it.second })
        compose.setContent {
            val settings by store.state.collectAsState()
            PbmTheme {
                GestureSettingsScreen(settings.gestures, { gestures -> store.update { it.copy(gestures = gestures) } }, onBack = {})
            }
        }
        for ((row, key, expected) in rows) {
            store.write(SettingsState())
            tap(row)
            compose.onNode(hasText("None") and hasAnyAncestor(isPopup())).performClick()
            compose.waitForIdle()
            assertEquals(row, SettingsState(gestures = expected), store.read())
            assertEquals(row, "None", context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString(key, null))
        }
    }

    @Test
    fun everySwitchOfTheAppearanceAndPlaybackPagesWritesItsOwnField() {
        var appearancePage by mutableStateOf(true)
        compose.setContent {
            val settings by store.state.collectAsState()
            PbmTheme {
                if (appearancePage) {
                    AppearanceSettingsScreen(settings.appearance, { value -> store.update { it.copy(appearance = value) } }, onBack = {})
                } else {
                    PlaybackSettingsScreen(settings, store::update, onBack = {})
                }
            }
        }
        // Each row is found by its summary: two of them are called "Next button".
        fun check(rows: List<Pair<String, (SettingsState) -> SettingsState>>) = rows.forEach { (summary, change) ->
            store.write(SettingsState())
            compose.waitForIdle()
            tap(summary)
            compose.waitForIdle()
            assertEquals(summary, change(SettingsState()), store.read())
        }
        fun appearance(change: (AppearanceSettings) -> AppearanceSettings): (SettingsState) -> SettingsState =
            { it.copy(appearance = change(it.appearance)) }
        check(
            listOf(
                "Show the large cover" to appearance { it.copy(showArtwork = false) },
                "Show title and artist" to appearance { it.copy(showTrackDetails = false) },
                "Show the button at the top of Now Playing" to appearance { it.copy(buttons = it.buttons.copy(nowPlayingClose = true)) },
                "Show the main playback button" to appearance { it.copy(buttons = it.buttons.copy(nowPlayingPlayPause = true)) },
                "Show the previous track button" to appearance { it.copy(buttons = it.buttons.copy(nowPlayingSkipPrevious = true)) },
                "Show the next track button" to appearance { it.copy(buttons = it.buttons.copy(nowPlayingSkipNext = true)) },
                "Show a heart that adds the song to your favorites" to
                    appearance { it.copy(buttons = it.buttons.copy(nowPlayingFavorite = false)) },
                "Show the skip button in the mini player" to appearance { it.copy(buttons = it.buttons.copy(miniPlayerSkipNext = true)) },
            ),
        )
        appearancePage = false
        check(
            listOf(
                "Forget played songs and pending requests when starting a shuffled list" to { it.copy(clearQueueOnShufflePlay = false) },
                "Drag the seek bar to move from the current position. Taps leave playback where it is." to { it.copy(relativeSeeking = true) },
                "When off, swiping PBM away from recent apps stops playback." to { it.copy(keepPlayingWhenClosed = true) },
            ),
        )
    }
}
