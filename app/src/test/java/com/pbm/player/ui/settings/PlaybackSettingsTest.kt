package com.pbm.player.ui.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaybackSettingsTest {
    @Test
    fun keepPlayingWhenClosedDefaultsOffAndPersists() {
        val prefs = SettingsPreferences(RuntimeEnvironment.getApplication())
        assertFalse(prefs.read().keepPlayingWhenClosed)
        prefs.write(prefs.read().copy(keepPlayingWhenClosed = true))
        assertTrue(SettingsPreferences(RuntimeEnvironment.getApplication()).read().keepPlayingWhenClosed)
        prefs.write(prefs.read().copy(keepPlayingWhenClosed = false))
        assertFalse(prefs.read().keepPlayingWhenClosed)
    }
}
