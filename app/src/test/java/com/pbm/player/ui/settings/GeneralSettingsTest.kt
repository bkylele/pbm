package com.pbm.player.ui.settings

import android.content.pm.PackageInfo
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.pbm.player.ui.theme.PbmTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GeneralSettingsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val app = RuntimeEnvironment.getApplication()
    private fun installedPackage(): PackageInfo = app.packageManager.getPackageInfo(app.packageName, 0)

    @Test
    fun showsWhichBuildIsInstalled() {
        val info = installedPackage().apply { versionName = "0.1.7-3-g1a2b3c4" }
        shadowOf(app.packageManager).installPackage(info)
        compose.setContent { PbmTheme { GeneralSettingsScreen("Music", {}, {}) } }
        compose.onNodeWithText("0.1.7-3-g1a2b3c4").assertIsDisplayed()
    }

    @Test
    @Config(fontScale = 2f, qualifiers = "w320dp-h640dp")
    fun backupsAreOfferedOnASmallScreenWithLargeText() {
        val pressed = mutableListOf<String>()
        compose.setContent { PbmTheme { GeneralSettingsScreen("Music", {}, {}, onSaveBackup = { pressed += "save" }, onRestoreBackup = { pressed += "restore" }) } }
        compose.onNodeWithText("Save to file").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("Restore").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(listOf("save", "restore"), pressed)
    }

    /** Every release up to 0.1.6 called itself 0.1.0 (1), so crash reports couldn't be told apart. */
    @Test
    fun theVersionIsNotTheOneAllOldReleasesHad() {
        assertTrue("built as ${installedPackage().versionName}", installedPackage().versionName != "0.1.0")
    }
}
