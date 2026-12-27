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
import com.pbm.player.ui.player.PlayerGestures
import com.pbm.player.ui.player.style.CoverShape
import com.pbm.player.ui.player.style.PlayerBackground
import com.pbm.player.ui.player.style.PlayerStyle
import com.pbm.player.ui.player.style.SeekBarStyle
import com.pbm.player.ui.player.style.SkipAnimation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * The settings, kept in preferences under names, so that an option that was removed safely resets.
 * The app's parts share [com.pbm.player.PbmApplication.settings]: change them with [update], which
 * can't bring back values that were replaced meanwhile, as writing an old copy would.
 */
class SettingsPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())

    /** What is saved, whoever saved it. */
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    /** Hears what others wrote. A field, because the preferences only hold their listeners weakly. */
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }

    init {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        refresh() // What was written before the listener was there.
    }

    /** Saves what [change] makes of the settings as they are now. */
    @Synchronized
    fun update(change: (SettingsState) -> SettingsState) = write(change(read()))

    @Synchronized
    private fun refresh() {
        _state.value = read()
    }

    fun read(): SettingsState {
        val default = SettingsState()
        val buttons = default.appearance.buttons
        val style = default.appearance.playerStyle
        fun flag(key: String, otherwise: Boolean) = prefs.getBoolean(key, otherwise)
        return SettingsState(
            gestures = GestureSettings.fold(default.gestures) { gestures, setting ->
                setting.set(gestures, choice(setting.key, setting.get(default.gestures)))
            },
            appearance = AppearanceSettings(
                buttons = PlayerButtons(
                    nowPlayingClose = flag("button_close", buttons.nowPlayingClose),
                    miniPlayerSkipNext = flag("button_mini_next", buttons.miniPlayerSkipNext),
                    nowPlayingPlayPause = flag("button_play_pause", buttons.nowPlayingPlayPause),
                    nowPlayingSkipPrevious = flag("button_previous", buttons.nowPlayingSkipPrevious),
                    nowPlayingSkipNext = flag("button_next", buttons.nowPlayingSkipNext),
                    nowPlayingFavorite = flag("button_favorite", buttons.nowPlayingFavorite),
                ),
                showArtwork = flag("show_artwork", default.appearance.showArtwork),
                showTrackDetails = flag("show_track_details", default.appearance.showTrackDetails),
                playerStyle = PlayerStyle(
                    cover = choice("style_cover", style.cover),
                    skip = choice("style_skip", style.skip),
                    seekBar = choice("style_seek_bar", style.seekBar),
                    background = choice("style_background", style.background),
                ),
            ),
            clearQueueOnShufflePlay = flag("clear_queue_on_shuffle_play", default.clearQueueOnShufflePlay),
            relativeSeeking = flag("relative_seeking", default.relativeSeeking),
            keepPlayingWhenClosed = flag("keep_playing_when_closed", default.keepPlayingWhenClosed),
            sound = SoundSettings(
                crossfadeSeconds = prefs.getInt("crossfade_seconds", default.sound.crossfadeSeconds)
                    .coerceIn(0, SoundSettings.MAX_CROSSFADE_SECONDS),
                leveling = choice("volume_leveling", default.sound.leveling),
                equalizer = EqualizerSettings(
                    enabled = flag("equalizer", default.sound.equalizer.enabled),
                    gainsDb = gains(prefs.getString("equalizer_gains", null)),
                ),
            ),
        )
    }

    @Synchronized
    fun write(state: SettingsState) {
        prefs.edit {
            GestureSettings.forEach { putString(it.key, it.get(state.gestures).name) }
            val a = state.appearance
            putBoolean("button_close", a.buttons.nowPlayingClose)
            putBoolean("button_mini_next", a.buttons.miniPlayerSkipNext)
            putBoolean("button_play_pause", a.buttons.nowPlayingPlayPause)
            putBoolean("button_previous", a.buttons.nowPlayingSkipPrevious)
            putBoolean("button_next", a.buttons.nowPlayingSkipNext)
            putBoolean("button_favorite", a.buttons.nowPlayingFavorite)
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
        refresh()
    }

    /** Every setting, for a [Backup]. */
    @Synchronized
    internal fun toJson(): JSONObject {
        write(read()) // Also the ones that were never changed.
        return prefs.toJson(prefs.all.keys)
    }

    /** Takes over the settings in [json]. Those it doesn't have stay as they are. */
    @Synchronized
    internal fun restore(json: JSONObject) {
        write(read())
        prefs.putAll(json, prefs.all.keys)
        refresh()
    }

    /** One number per band. Anything else, such as gains for other bands, counts as no change to the sound. */
    private fun gains(saved: String?): List<Float> = saved?.split(' ')
        ?.mapNotNull { it.toFloatOrNull()?.takeIf(Float::isFinite) }
        ?.takeIf { it.size == EqualizerSettings.BANDS_HZ.size }
        ?.map { it.coerceIn(-EqualizerSettings.MAX_GAIN_DB, EqualizerSettings.MAX_GAIN_DB) }
        ?: EqualizerSettings.FLAT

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
    val buttons: PlayerButtons = PlayerButtons.Default,
    val showArtwork: Boolean = true,
    val showTrackDetails: Boolean = true,
    /** How Now Playing looks and moves. */
    val playerStyle: PlayerStyle = PlayerStyle.Default,
)
