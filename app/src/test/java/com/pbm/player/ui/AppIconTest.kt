package com.pbm.player.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.core.graphics.createBitmap
import com.pbm.player.R
import com.pbm.player.testing.NativeBuffersRule
import com.pbm.player.ui.library.LibraryScreen
import com.pbm.player.ui.library.LibraryUiState
import com.pbm.player.ui.library.MASCOT_TAG
import com.pbm.player.ui.theme.PbmTheme
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The mascot: on the launcher, and beside the app's name. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class AppIconTest {
    @get:Rule(order = 0)
    val buffers = NativeBuffersRule()

    @get:Rule
    val compose = createComposeRule()

    private fun Bitmap.pixels() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

    /** The places of the pixels that [layer] of the icon draws, at 4 pixels per dp of its 108. */
    private fun drawn(layer: Drawable): List<Pair<Int, Int>> {
        val bitmap = createBitmap(SIDE, SIDE)
        layer.setBounds(0, 0, SIDE, SIDE)
        layer.draw(Canvas(bitmap))
        return bitmap.pixels().withIndex().filter { (_, color) -> color ushr 24 > 128 }.map { (i, _) -> i % SIDE to i / SIDE }
    }

    @Test
    fun noLauncherCutsTheMascotOffAndTheThemedOneIsInTheSamePlace() {
        val icon = RuntimeEnvironment.getApplication().getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val foreground = drawn(icon.foreground)
        val furthest = foreground.maxOf { (x, y) -> hypot(x + 0.5 - SIDE / 2, y + 0.5 - SIDE / 2) } / 4
        assertTrue("$furthest dp from the middle", furthest <= 33)
        assertEquals("the background covers everything", SIDE * SIDE, drawn(icon.background).size)

        fun edges(of: List<Pair<Int, Int>>) = listOf(of.minOf { it.first }, of.maxOf { it.first }, of.minOf { it.second }, of.maxOf { it.second })
        val themed = edges(drawn(checkNotNull(icon.monochrome)))
        edges(foreground).zip(themed).forEach { (a, b) -> assertTrue("${edges(foreground)} and $themed", a - b in -2..2) }
    }

    @Test
    fun theMascotBesideTheNameHasTheThemesColor() {
        var dark by mutableStateOf(false)
        var accent = Color.Unspecified
        compose.setContent {
            PbmTheme(darkTheme = dark, dynamicColor = false) {
                accent = MaterialTheme.colorScheme.primary
                LibraryScreen({ LibraryUiState(folderName = "Music") }, { null }, {}, {}, { _, _ -> }, {})
            }
        }
        val accents = listOf(false, true).map { theme ->
            dark = theme
            compose.waitForIdle()
            val mascot = compose.onNodeWithTag(MASCOT_TAG, useUnmergedTree = true)
            val pixels = mascot.captureToImage().asAndroidBitmap().pixels()
            assertTrue("dark: $theme", pixels.count { it == accent.toArgb() } > pixels.size / 3)
            val name = compose.onNodeWithText("PBM", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val place = mascot.fetchSemanticsNode().boundsInRoot
            assertTrue("beside the name", place.right < name.left && name.left - place.right < 48 && place.center.y - name.center.y in -3f..3f)
            accent
        }
        assertEquals("both themes were seen", 2, accents.distinct().size)
    }

    private companion object {
        const val SIDE = 432
    }
}
