package com.pbm.player.ui.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import com.pbm.player.playback.sound.EqualizerPreset
import com.pbm.player.playback.sound.EqualizerSettings
import com.pbm.player.playback.sound.SoundSettings
import com.pbm.player.playback.sound.VolumeLeveling
import com.pbm.player.ui.theme.PbmTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h852dp")
class SoundSettingsTest {
    @get:Rule val compose = createComposeRule()

    private val context: Context = RuntimeEnvironment.getApplication()
    private var sound by mutableStateOf(SoundSettings())
    private var openedEqualizer = false
    private var openedPanel = false

    private fun showSound() = compose.setContent {
        PbmTheme { SoundSettingsScreen(sound, { sound = it }, onEqualizer = { openedEqualizer = true }, onBack = {}) }
    }

    private fun showEqualizer(hasPanel: Boolean = true) = compose.setContent {
        PbmTheme {
            EqualizerScreen(
                sound.equalizer, { sound = sound.copy(equalizer = it) }, onBack = {},
                onSystemEffects = if (hasPanel) ({ openedPanel = true }) else null,
            )
        }
    }

    @Test
    fun crossfadeGoesFromOffToTwelveSecondsInWholeSeconds() {
        showSound()
        val slider = compose.onNodeWithContentDescription("Crossfade")
        slider.assert(hasStateDescription("Off"))
        for ((wanted, shown) in listOf(1f to "1 second", 5.3f to "5 seconds", 12f to "12 seconds", 0f to "Off")) {
            slider.performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(wanted)) }
            slider.assert(hasStateDescription(shown))
            assertEquals(wanted.toInt(), sound.crossfadeSeconds)
        }
    }

    @Test
    fun aVolumeLevelingModeCanBeChosen() {
        showSound()
        compose.onNodeWithText("By album").performScrollTo().performClick().assertIsSelected()
        assertEquals(VolumeLeveling.Album, sound.leveling)
        compose.onNodeWithText("Equalizer").performScrollTo().performClick()
        assertTrue(openedEqualizer)
    }

    @Test
    fun draggingABandChangesOnlyThatBandAndTurnsTheEqualizerOn() {
        showEqualizer()
        val band = compose.onNodeWithContentDescription("125 hertz")
        band.performTouchInput { down(center); moveBy(Offset(0f, -height / 8f)); moveTo(topCenter); up() }
        assertTrue(sound.equalizer.enabled)
        assertEquals(EqualizerSettings.FLAT.toMutableList().also { it[2] = 12f }, sound.equalizer.gainsDb)
        band.assert(hasStateDescription("+12 dB"))
        band.performTouchInput { click(center) }
        assertEquals(0f, sound.equalizer.gainsDb[2], 1f)
    }

    @Test
    fun bandsWorkWithAScreenReader() {
        showEqualizer()
        val band = compose.onNodeWithContentDescription("8000 hertz")
        band.performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(-4f)) }
        band.assert(hasStateDescription("-4 dB"))
        assertEquals(-4f, sound.equalizer.gainsDb[8])
    }

    @Test
    fun aPresetSetsEveryBand() {
        showEqualizer()
        compose.onNodeWithText("Rock").performScrollTo().performClick().assertIsSelected()
        assertEquals(EqualizerSettings(true, EqualizerPreset.Rock.gainsDb), sound.equalizer)
        compose.onNodeWithText("Phone's sound effects").performScrollTo().performClick()
        assertTrue(openedPanel)
    }

    @Test
    fun aPhoneWithoutAnEqualizerDoesNotOfferIt() {
        showEqualizer(hasPanel = false)
        compose.onNodeWithText("Phone's sound effects").assertDoesNotExist()
    }

    @Test
    fun soundSettingsAreRemembered() {
        val prefs = SettingsPreferences(context)
        val chosen = SoundSettings(7, VolumeLeveling.Song, EqualizerSettings(true, EqualizerPreset.Jazz.gainsDb))
        assertEquals(SoundSettings(), prefs.read().sound)
        prefs.write(prefs.read().copy(sound = chosen))
        assertEquals(chosen, SettingsPreferences(context).read().sound)

        // Values from another version, or a damaged file, fall back to the defaults.
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putInt("crossfade_seconds", 99).putString("volume_leveling", "Radio").putString("equalizer_gains", "1 2 x").commit()
        val read = prefs.read().sound
        assertEquals(12, read.crossfadeSeconds)
        assertEquals(VolumeLeveling.Off, read.leveling)
        assertEquals(EqualizerSettings.FLAT, read.equalizer.gainsDb)
    }

    @Test
    fun presetsAreAllDifferentAndWithinTheRange() {
        val gains = EqualizerPreset.entries.map { it.gainsDb }
        assertEquals(gains.size, gains.distinct().size)
        assertFalse(gains.flatten().any { it < -EqualizerSettings.MAX_GAIN_DB || it > EqualizerSettings.MAX_GAIN_DB })
        assertTrue(gains.all { it.size == EqualizerSettings.BANDS_HZ.size })
    }
}
