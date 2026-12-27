package com.pbm.player.ui.settings

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsPreferencesTest {
    private val context = RuntimeEnvironment.getApplication()
    private val saved = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Phones and backup files hold these names and values: changing one loses the user's choice. */
    @Test
    fun savesUnderTheSameNames() {
        SettingsPreferences(context).write(SettingsState())
        assertEquals(
            mapOf(
                "artwork_tap" to "PlayPause", "artwork_double_tap" to "ShowAlbum", "artwork_long_press" to "ShowArtist",
                "artwork_swipe_left" to "Next", "artwork_swipe_right" to "Previous", "now_playing_swipe_down" to "ClosePlayer",
                "mini_swipe_left" to "Next", "mini_swipe_right" to "Previous", "mini_swipe_up" to "OpenPlayer",
                "list_swipe_left" to "QueueBack", "list_swipe_right" to "QueueFront",
                "queue_swipe_left" to "QueueBack", "queue_swipe_right" to "QueueFront",
                "button_close" to false, "button_mini_next" to false, "button_play_pause" to false, "button_previous" to false,
                "button_next" to false, "button_favorite" to true, "show_artwork" to true, "show_track_details" to true,
                "style_cover" to "Rounded", "style_skip" to "Slide", "style_seek_bar" to "Standard", "style_background" to "Gradient",
                "clear_queue_on_shuffle_play" to true, "relative_seeking" to false, "keep_playing_when_closed" to false,
                "crossfade_seconds" to 0, "volume_leveling" to "Off", "equalizer" to false,
                "equalizer_gains" to SettingsState().sound.equalizer.gainsDb.joinToString(" "),
            ),
            saved.all,
        )
    }

    @Test
    fun theStateIsWhatIsSavedWhoeverSavedIt() {
        val shared = SettingsPreferences(context)
        SettingsPreferences(context).write(SettingsState(relativeSeeking = true))
        assertEquals(SettingsState(relativeSeeking = true), shared.state.value)
        saved.edit().putBoolean("keep_playing_when_closed", true).commit()
        assertEquals(SettingsState(relativeSeeking = true, keepPlayingWhenClosed = true), shared.state.value)
        saved.edit().clear().commit()
        assertEquals(SettingsState(), shared.state.value)

        shared.update { it.copy(relativeSeeking = true) }
        assertEquals(SettingsState(relativeSeeking = true), shared.state.value)
    }
}
