package com.pbm.player.ui.settings

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pbm.player.data.ArtworkSource
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.realisticLibrary
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.ui.player.style.CoverShape
import com.pbm.player.ui.player.style.PlayerBackground
import com.pbm.player.ui.player.style.PlayerStyle
import com.pbm.player.ui.player.style.SeekBarStyle
import com.pbm.player.ui.player.style.SkipAnimation
import com.pbm.player.ui.player.style.StyleLab
import com.pbm.player.ui.player.style.StyleLab.bitmap
import com.pbm.player.ui.player.style.StyleLab.loadImages
import com.pbm.player.ui.theme.PbmTheme
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-hdpi")
class PlayerStyleSettingsTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun loadNativeBufferClassesOnTheMainThread() {
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(ByteBuffer.allocate(16))
    }

    private fun preferences() = SettingsPreferences(RuntimeEnvironment.getApplication())

    @Test
    fun everyOptionIsSavedAndReadBack() {
        assertEquals("the plain player until the user picks something", PlayerStyle(), preferences().read().appearance.playerStyle)
        val styles = List(maxOf(CoverShape.entries.size, SkipAnimation.entries.size, SeekBarStyle.entries.size)) { i ->
            PlayerStyle(
                CoverShape.entries[i % CoverShape.entries.size],
                SkipAnimation.entries[i % SkipAnimation.entries.size],
                SeekBarStyle.entries[i % SeekBarStyle.entries.size],
                PlayerBackground.entries[i % PlayerBackground.entries.size],
            )
        }
        for (style in styles) {
            preferences().run { write(read().run { copy(appearance = appearance.copy(playerStyle = style)) }) }
            assertEquals(style, preferences().read().appearance.playerStyle)
        }
    }

    @Test
    fun anOptionThatNoLongerExistsGoesBackToThePlainOne() {
        val saved = RuntimeEnvironment.getApplication().getSharedPreferences("settings", Context.MODE_PRIVATE)
        saved.edit().putString("style_cover", "Hologram").putString("style_skip", "Cube").commit()
        assertEquals(PlayerStyle(skip = SkipAnimation.Cube), preferences().read().appearance.playerStyle)
    }

    @Test
    fun aTileChoosesItsOptionAndResetBringsThePlainPlayerBack() {
        var style by mutableStateOf(PlayerStyle.Default)
        compose.setContent { PbmTheme(dynamicColor = false) { PlayerStyleSettingsScreen(style, { style = it }, onBack = {}) } }
        fun tile(name: String) = compose.onNode(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))

        tile("Rounded").assertIsSelected()
        tile("Square").assertIsNotSelected().performClick()
        assertEquals(PlayerStyle(cover = CoverShape.Square), style)
        tile("Square").assertIsSelected()
        tile("Rounded").assertIsNotSelected()
        tile("Card deck").performClick()
        tile("Squiggle").performClick()
        // The reset button is the last thing on the page: with it, all of the rows are in view.
        compose.onNodeWithText("Reset player style").performScrollTo()
        tile("Aurora").performClick()
        assertEquals(PlayerStyle(CoverShape.Square, SkipAnimation.CardDeck, SeekBarStyle.Squiggle, PlayerBackground.Aurora), style)

        compose.onNodeWithText("Reset player style").performScrollTo().performClick()
        assertEquals(PlayerStyle.Default, style)
        compose.onNodeWithText("Reset player style").assertDoesNotExist()
    }

    @Test
    fun everyOptionCanBeReached() {
        compose.setContent { PbmTheme(dynamicColor = false) { PlayerStyleSettingsScreen(PlayerStyle.Default, {}, onBack = {}) } }
        val rows = listOf(
            listOf("Rounded", "Square", "Circle", "Turntable", "Record sleeve", "CD", "Cassette", "Wavy square", "Cookie", "Shapeshifter"),
            listOf("Slide", "Card deck", "Carousel", "Cover flow", "Jukebox", "Record crate", "Flip", "Cube", "Vortex"),
            listOf("Standard", "Squiggle", "Waveform", "Slim", "Dots", "Liquid", "Guitar string"),
            listOf("Gradient", "Blurred cover", "Aurora", "Plain"),
        )
        assertEquals(
            CoverShape.entries.size + SkipAnimation.entries.size + SeekBarStyle.entries.size + PlayerBackground.entries.size,
            rows.sumOf { it.size },
        )
        for (row in rows) for (name in row) {
            // The first of each row is composed from the start; it leads to the row it is in.
            compose.onNode(hasScrollToKeyAction() and SemanticsMatcher("row of ${row.first()}") { node ->
                node.children.any { child -> child.config.getOrElseNullable(SemanticsProperties.Text) { null }?.any { it.text in row } == true }
            }).performScrollToNode(hasText(name))
        }
    }

    /** The preview is the real thing: swiping its cover skips, and its seek bar seeks. */
    @Test
    fun thePreviewCanBeSwipedAndSeeked() {
        val covers = StyleLab.covers().map { ArtworkSource.ImageFile(it) }
        compose.setContent {
            PbmTheme(dynamicColor = false) {
                Surface { PlayerStyleSettingsScreen(PlayerStyle(skip = SkipAnimation.Carousel), {}, onBack = {}, samples = covers) }
            }
        }
        compose.loadImages(compose.onRoot())
        val artwork = compose.onNodeWithContentDescription("Album artwork")
        fun middle() = artwork.bitmap().run { getPixel(width / 2, height / 3) }
        val first = middle()
        artwork.performTouchInput { swipeLeft(durationMillis = 120) }
        compose.loadImages(compose.onRoot())
        assertTrue("the next cover is shown after a swipe", first != middle())

        val seekBar = compose.onNodeWithContentDescription("Seek bar")
        fun shown() = seekBar.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        seekBar.performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(150_000f)) }
        compose.waitForIdle()
        assertEquals(150_000f, shown(), 1_000f)
    }

    @Test
    fun thePreviewOffersOnlyWhatItCanDo() {
        compose.setContent { PbmTheme(dynamicColor = false) { PlayerStyleSettingsScreen(PlayerStyle.Default, {}, onBack = {}) } }
        val actions = compose.onNodeWithContentDescription("Album artwork").fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label }
        assertEquals(3, actions.size)
        assertTrue("$actions", actions.none { "album" in it.lowercase() || "artist" in it.lowercase() })
    }

    /** With the app out of sight but kept alive by the music, a page left open must not keep it busy. */
    @Test
    fun thePreviewStandsStillWhileTheAppIsOutOfSight() {
        val screen = object : LifecycleOwner { override val lifecycle = LifecycleRegistry.createUnsafe(this) }
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { screen.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides screen) {
                PbmTheme(dynamicColor = false) { PlayerStyleSettingsScreen(PlayerStyle.Default, {}, onBack = {}) }
            }
        }
        fun position() = compose.onNodeWithContentDescription("Seek bar").fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        fun after(seconds: Int): Float { compose.mainClock.advanceTimeBy(seconds * 1_000L); return position() }
        val start = after(1)
        val running = after(4)
        assertEquals("plays while in sight", start + 4_000f, running, 1_000f)
        compose.runOnUiThread { screen.lifecycle.currentState = Lifecycle.State.CREATED }
        val hidden = after(1)
        assertEquals(hidden, after(10), 0f)
        compose.runOnUiThread { screen.lifecycle.currentState = Lifecycle.State.RESUMED }
        assertEquals("goes on when it's back", hidden + 4_000f, after(4), 1_000f)
    }

    @Test
    fun thePreviewUsesThePlayingSongsCoverFirst() {
        val albums = StyleLab.covers()
        val library = MusicLibrary(realisticLibrary(3_000).mapIndexed { i, song -> song.copy(artworkUri = albums[i % 3]) })
        val playing = ArtworkSource.ImageFile(albums[5])
        val covers = previewCovers(PlayerUiState(currentArtwork = playing), library)
        assertEquals(playing, covers.first())
        assertEquals(covers.distinct(), covers)
        assertEquals(4, covers.size)
        assertEquals(emptyList<ArtworkSource>(), previewCovers(PlayerUiState(), MusicLibrary(emptyList())))
    }

    @Test
    fun picturesOfThePage() {
        val covers = StyleLab.covers().map { ArtworkSource.ImageFile(it) }
        val looks = listOf(
            PlayerStyle() to false,
            PlayerStyle(CoverShape.Vinyl, SkipAnimation.Jukebox, SeekBarStyle.Squiggle, PlayerBackground.Aurora) to false,
            PlayerStyle(CoverShape.WavySquare, SkipAnimation.CardDeck, SeekBarStyle.Waveform, PlayerBackground.BlurredCover) to true,
            PlayerStyle(CoverShape.Morphing, SkipAnimation.Vortex, SeekBarStyle.GuitarString, PlayerBackground.Plain) to true,
        )
        var look by mutableStateOf(looks[0])
        compose.setContent {
            androidx.compose.runtime.key(look) {
                PbmTheme(darkTheme = look.second, dynamicColor = false) {
                    Surface { PlayerStyleSettingsScreen(look.first, {}, onBack = {}, samples = covers) }
                }
            }
        }
        val frames = looks.map { next ->
            compose.mainClock.autoAdvance = false
            compose.runOnUiThread { look = next }
            compose.loadImages(compose.onRoot())
            compose.mainClock.advanceTimeBy(1_200)
            next.first.skip.name to compose.onRoot().bitmap()
        }
        StyleLab.sheet("settings", frames, columns = 4, scale = 0.6f)
    }
}
