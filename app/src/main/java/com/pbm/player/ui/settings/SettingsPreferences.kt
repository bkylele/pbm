package com.pbm.player.ui.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.pbm.player.data.putAll
import com.pbm.player.data.toJson
import com.pbm.player.playback.sound.EqualizerSettings
import com.pbm.player.playback.sound.SoundSettings
import com.pbm.player.playback.sound.VolumeLeveling
import com.pbm.player.ui.player.PlayerButtons
import com.pbm.player.ui.player.PlayerGestureAction
import com.pbm.player.ui.player.PlayerGestures
import com.pbm.player.ui.player.style.CoverShape
import com.pbm.player.ui.player.style.PlayerBackground
import com.pbm.player.ui.player.style.PlayerStyle
import com.pbm.player.ui.player.style.SeekBarStyle
import com.pbm.player.ui.player.style.SkipAnimation
import org.json.JSONObject

/** Persisted user-facing player settings. Values are kept as names so removed options safely reset. */
class SettingsPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun read(): SettingsState = SettingsState(
        gestures = PlayerGestures(
            artworkTap = action("artwork_tap", PlayerGestureAction.PlayPause),
            artworkDoubleTap = action("artwork_double_tap", PlayerGestureAction.ShowAlbum),
            artworkLongPress = action("artwork_long_press", PlayerGestureAction.ShowArtist),
            artworkSwipeLeft = action("artwork_swipe_left", PlayerGestureAction.Next),
            artworkSwipeRight = action("artwork_swipe_right", PlayerGestureAction.Previous),
            nowPlayingSwipeDown = action("now_playing_swipe_down", PlayerGestureAction.ClosePlayer),
            miniPlayerSwipeLeft = action("mini_swipe_left", PlayerGestureAction.Next),
            miniPlayerSwipeRight = action("mini_swipe_right", PlayerGestureAction.Previous),
            miniPlayerSwipeUp = action("mini_swipe_up", PlayerGestureAction.OpenPlayer),
            listSwipeLeft = action("list_swipe_left", PlayerGestureAction.QueueBack),
            listSwipeRight = action("list_swipe_right", PlayerGestureAction.QueueFront),
            queueSwipeLeft = action("queue_swipe_left", PlayerGestureAction.QueueBack),
            queueSwipeRight = action("queue_swipe_right", PlayerGestureAction.QueueFront),
        ),
        appearance = AppearanceSettings(
            nowPlayingClose = prefs.getBoolean("button_close", false),
            miniPlayerSkipNext = prefs.getBoolean("button_mini_next", false),
            nowPlayingPlayPause = prefs.getBoolean("button_play_pause", false),
            nowPlayingSkipPrevious = prefs.getBoolean("button_previous", false),
            nowPlayingSkipNext = prefs.getBoolean("button_next", false),
            nowPlayingFavorite = prefs.getBoolean("button_favorite", true),
            showArtwork = prefs.getBoolean("show_artwork", true),
            showTrackDetails = prefs.getBoolean("show_track_details", true),
            playerStyle = PlayerStyle(
                cover = choice("style_cover", CoverShape.Rounded),
                skip = choice("style_skip", SkipAnimation.Slide),
                seekBar = choice("style_seek_bar", SeekBarStyle.Standard),
                background = choice("style_background", PlayerBackground.Gradient),
            ),
        ),
        clearQueueOnShufflePlay = prefs.getBoolean("clear_queue_on_shuffle_play", true),
        relativeSeeking = prefs.getBoolean("relative_seeking", false),
        keepPlayingWhenClosed = prefs.getBoolean("keep_playing_when_closed", false),
        sound = SoundSettings(
            crossfadeSeconds = prefs.getInt("crossfade_seconds", 0).coerceIn(0, SoundSettings.MAX_CROSSFADE_SECONDS),
            leveling = choice("volume_leveling", VolumeLeveling.Off),
            equalizer = EqualizerSettings(
                enabled = prefs.getBoolean("equalizer", false),
                gainsDb = gains(prefs.getString("equalizer_gains", null)),
            ),
        ),
    )

    fun write(state: SettingsState) {
        val g = state.gestures
        prefs.edit {
            putString("artwork_tap", g.artworkTap.name)
            putString("artwork_double_tap", g.artworkDoubleTap.name)
            putString("artwork_long_press", g.artworkLongPress.name)
            putString("artwork_swipe_left", g.artworkSwipeLeft.name)
            putString("artwork_swipe_right", g.artworkSwipeRight.name)
            putString("now_playing_swipe_down", g.nowPlayingSwipeDown.name)
            putString("mini_swipe_left", g.miniPlayerSwipeLeft.name)
            putString("mini_swipe_right", g.miniPlayerSwipeRight.name)
            putString("mini_swipe_up", g.miniPlayerSwipeUp.name)
            putString("list_swipe_left", g.listSwipeLeft.name)
            putString("list_swipe_right", g.listSwipeRight.name)
            putString("queue_swipe_left", g.queueSwipeLeft.name)
            putString("queue_swipe_right", g.queueSwipeRight.name)
            val a = state.appearance
            putBoolean("button_close", a.nowPlayingClose)
            putBoolean("button_mini_next", a.miniPlayerSkipNext)
            putBoolean("button_play_pause", a.nowPlayingPlayPause)
            putBoolean("button_previous", a.nowPlayingSkipPrevious)
            putBoolean("button_next", a.nowPlayingSkipNext)
            putBoolean("button_favorite", a.nowPlayingFavorite)
            putBoolean("show_artwork", a.showArtwork)
            putBoolean("show_track_details", a.showTrackDetails)
            putString("style_cover", a.playerStyle.cover.name)
            putString("style_skip", a.playerStyle.skip.name)
            putString("style_seek_bar", a.playerStyle.seekBar.name)
            putString("style_background", a.playerStyle.background.name)
            putBoolean("clear_queue_on_shuffle_play", state.clearQueueOnShufflePlay)
            putBoolean("relative_seeking", state.relativeSeeking)
            putBoolean("keep_playing_when_closed", state.keepPlayingWhenClosed)
            putInt("crossfade_seconds", state.sound.crossfadeSeconds)
            putString("volume_leveling", state.sound.leveling.name)
            putBoolean("equalizer", state.sound.equalizer.enabled)
            putString("equalizer_gains", state.sound.equalizer.gainsDb.joinToString(" "))
        }
    }

    /** Every setting, for a [Backup]. */
    internal fun toJson(): JSONObject {
        write(read()) // Also the ones that were never changed.
        return prefs.toJson(prefs.all.keys)
    }

    /** Takes over the settings in [json]. Those it doesn't have stay as they are. */
    internal fun restore(json: JSONObject) {
        write(read())
        prefs.putAll(json, prefs.all.keys)
    }

    /** Calls [onChange] whenever a setting has been changed anywhere in the app, until the result is closed. */
    fun follow(onChange: (SettingsState) -> Unit): AutoCloseable {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> onChange(read()) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return AutoCloseable { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /** One number per band. Anything else, such as gains for other bands, counts as no change to the sound. */
    private fun gains(saved: String?): List<Float> = saved?.split(' ')
        ?.mapNotNull { it.toFloatOrNull()?.takeIf(Float::isFinite) }
        ?.takeIf { it.size == EqualizerSettings.BANDS_HZ.size }
        ?.map { it.coerceIn(-EqualizerSettings.MAX_GAIN_DB, EqualizerSettings.MAX_GAIN_DB) }
        ?: EqualizerSettings.FLAT

    private fun action(key: String, default: PlayerGestureAction): PlayerGestureAction = choice(key, default)

    private inline fun <reified T : Enum<T>> choice(key: String, default: T): T =
        prefs.getString(key, null)?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default
}

data class SettingsState(
    val gestures: PlayerGestures = PlayerGestures.Default,
    val appearance: AppearanceSettings = AppearanceSettings(),
    val clearQueueOnShufflePlay: Boolean = true,
    val relativeSeeking: Boolean = false,
    /** When false, swiping the app away from recent apps stops playback. */
    val keepPlayingWhenClosed: Boolean = false,
    val sound: SoundSettings = SoundSettings(),
)

data class AppearanceSettings(
    val nowPlayingClose: Boolean = false,
    val miniPlayerSkipNext: Boolean = false,
    val nowPlayingPlayPause: Boolean = false,
    val nowPlayingSkipPrevious: Boolean = false,
    val nowPlayingSkipNext: Boolean = false,
    val nowPlayingFavorite: Boolean = true,
    val showArtwork: Boolean = true,
    val showTrackDetails: Boolean = true,
    /** How Now Playing looks and moves. */
    val playerStyle: PlayerStyle = PlayerStyle.Default,
) {
    fun toPlayerButtons() = PlayerButtons(nowPlayingClose, miniPlayerSkipNext, nowPlayingPlayPause,
        nowPlayingSkipPrevious, nowPlayingSkipNext, nowPlayingFavorite)
}
