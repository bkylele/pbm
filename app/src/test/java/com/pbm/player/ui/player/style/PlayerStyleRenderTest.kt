package com.pbm.player.ui.player.style

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import com.pbm.player.data.ArtworkSource
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.ui.player.NowPlayingScreen
import com.pbm.player.ui.player.SeekBar
import com.pbm.player.ui.player.TURNTABLE_ARM_TAG
import com.pbm.player.ui.player.style.StyleLab.bitmap
import com.pbm.player.ui.player.style.StyleLab.loadImages
import com.pbm.player.ui.theme.PbmTheme
import java.nio.ByteBuffer
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pictures of every cover shape, seek bar and background over time, in `app/build/screenshots/styles/`. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-hdpi")
class PlayerStyleRenderTest {

    @get:Rule
    val compose = createComposeRule()

    @Before
    fun loadNativeBufferClassesOnTheMainThread() {
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(ByteBuffer.allocate(16))
    }

    @Test
    fun coverShapes() {
        val cover = ArtworkSource.ImageFile(StyleLab.covers()[1])
        var playing by mutableStateOf(false)
        val shapes = CoverShape.entries
        compose.setContent {
            PbmTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column {
                        shapes.chunked(3).forEach { row ->
                            androidx.compose.foundation.layout.Row {
                                row.forEach { shape ->
                                    Box(Modifier.testTag(shape.name).padding(6.dp).size(124.dp)) {
                                        StyledCover(shape, cover, rememberPlayClock(playing, shape.animated), Modifier.matchParentSize(), progress = { 0.4f })
                                        if (shape == CoverShape.Vinyl) {
                                            Box(Modifier.matchParentSize().tonearm({ if (playing) 1f else 0f }, { 0.4f }))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.loadImages(compose.onRoot())
        compose.mainClock.autoAdvance = false
        val frames = shapes.associateWith { mutableListOf<Pair<String, Bitmap>>() }
        fun capture(label: String) = shapes.forEach { shape -> frames.getValue(shape) += "$shape $label" to compose.onNodeWithTag(shape.name).bitmap() }
        capture("paused")
        change { playing = true }
        repeat(7) { i ->
            compose.mainClock.advanceTimeBy(400)
            capture("${(i + 1) * 400} ms")
        }
        StyleLab.sheet("covers", shapes.flatMap { frames.getValue(it) }, columns = 8, scale = 1f)
    }

    private fun change(block: () -> Unit) {
        compose.runOnUiThread { Snapshot.withMutableSnapshot(block) }
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
    }

    @Test
    fun seekBarsLight() = seekBars(dark = false)

    @Test
    fun seekBarsDark() = seekBars(dark = true)

    private fun seekBars(dark: Boolean) {
        var playing by mutableStateOf(false)
        var waveform by mutableStateOf<com.pbm.player.data.Waveform?>(null)
        var position by mutableLongStateOf(80_000L)
        val styles = SeekBarStyle.entries
        compose.setContent {
            PbmTheme(darkTheme = dark, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column {
                        styles.forEach { style ->
                            Box(Modifier.testTag(style.name).fillMaxWidth().padding(horizontal = 24.dp, vertical = 2.dp)) {
                                SeekBar({ position }, 200_000L, { position = it }, style = style, playing = playing, waveform = rememberLiveWaveform(waveform))
                            }
                        }
                    }
                }
            }
        }
        compose.mainClock.autoAdvance = false
        val frames = styles.associateWith { mutableListOf<Pair<String, Bitmap>>() }
        fun capture(label: String) = styles.forEach { style -> frames.getValue(style) += "$style $label" to compose.onNodeWithTag(style.name).bitmap() }
        capture("paused, shape unknown")
        change { playing = true }
        compose.mainClock.advanceTimeBy(1_400)
        capture("playing, shape unknown")
        change { waveform = StyleLab.waveform }
        compose.mainClock.advanceTimeBy(400)
        capture("playing, growing")
        compose.mainClock.advanceTimeBy(1_000)
        repeat(3) { i ->
            compose.mainClock.advanceTimeBy(96)
            capture("playing +${(i + 1) * 96} ms")
        }
        styles.forEach { style ->
            // One finger at a time: each bar is held, photographed, let go and photographed again.
            val bar = compose.onNodeWithTag(style.name)
            bar.performTouchInput { down(Offset(width * 0.40f, height * 0.35f)); moveTo(Offset(width * 0.55f, height * 0.35f)); moveTo(Offset(width * 0.62f, height * 0.35f)) }
            compose.mainClock.advanceTimeBy(400)
            frames.getValue(style) += "$style held" to bar.bitmap()
            bar.performTouchInput { up() }
            compose.mainClock.advanceTimeBy(64)
            frames.getValue(style) += "$style let go +64 ms" to bar.bitmap()
            compose.mainClock.advanceTimeBy(48)
            frames.getValue(style) += "$style let go +112 ms" to bar.bitmap()
            change { position = 80_000L }
            compose.mainClock.advanceTimeBy(1_000)
        }
        StyleLab.sheet("seekbars-${if (dark) "dark" else "light"}", styles.flatMap { frames.getValue(it) }, columns = 3, scale = 0.9f, background = if (dark) 0xFF505050.toInt() else 0xFF808080.toInt())
    }

    @Test
    fun screens() {
        val covers = StyleLab.covers()
        val looks = listOf(
            Triple(PlayerStyle(CoverShape.Vinyl, SkipAnimation.Jukebox, SeekBarStyle.Squiggle, PlayerBackground.Aurora), 1, false),
            Triple(PlayerStyle(CoverShape.WavySquare, SkipAnimation.Slide, SeekBarStyle.Waveform, PlayerBackground.BlurredCover), 3, false),
            Triple(PlayerStyle(CoverShape.Rounded, SkipAnimation.CardDeck, SeekBarStyle.Dots, PlayerBackground.Gradient), 2, false),
            Triple(PlayerStyle(CoverShape.Sleeve, SkipAnimation.Slide, SeekBarStyle.GuitarString, PlayerBackground.Plain), 0, false),
            Triple(PlayerStyle(CoverShape.CompactDisc, SkipAnimation.Carousel, SeekBarStyle.Liquid, PlayerBackground.BlurredCover), 1, true),
            Triple(PlayerStyle(CoverShape.Cassette, SkipAnimation.Slide, SeekBarStyle.Slim, PlayerBackground.Aurora), 5, true),
            Triple(PlayerStyle(CoverShape.Morphing, SkipAnimation.Slide, SeekBarStyle.Waveform, PlayerBackground.Aurora), 0, true),
            Triple(PlayerStyle(CoverShape.Rounded, SkipAnimation.CoverFlow, SeekBarStyle.Squiggle, PlayerBackground.Gradient), 4, true),
        )
        // The waves and discs only move while the test drives the clock itself, from the start.
        compose.mainClock.autoAdvance = false
        var look by mutableStateOf(looks[0])
        compose.setContent {
            androidx.compose.runtime.key(look) {
                val (style, song, dark) = look
                PbmTheme(darkTheme = dark, dynamicColor = false) {
                    CompositionLocalProvider(LocalWaveformSource provides WaveformSource { _, _ -> StyleLab.waveform }) {
                        Surface { NowPlayingScreen(StyleLab.state(covers, song), NoOpPlayerActions, onCollapse = {}, style = style) }
                    }
                }
            }
        }
        val frames = looks.map { next ->
            change { look = next }
            compose.loadImages(compose.onRoot())
            compose.mainClock.advanceTimeBy(1_500)
            next.first.run { "$cover, $seekBar, $background" } to compose.onRoot().bitmap()
        }
        StyleLab.sheet("screens", frames, columns = 4, scale = 0.6f)
        compose.onNodeWithContentDescription("Seek bar").fetchSemanticsNode()
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-hdpi")
    fun landscapePhone() = layout(
        "landscape", PlayerStyle(CoverShape.Vinyl, SkipAnimation.Jukebox, SeekBarStyle.Waveform, PlayerBackground.Aurora),
    ) { NowPlayingScreen(StyleLab.state(it, 3), NoOpPlayerActions, onCollapse = {}, style = shown) }

    @Test
    @Config(qualifiers = "w673dp-h841dp-hdpi")
    fun unfoldedPhone() = layout(
        "unfolded", PlayerStyle(CoverShape.Vinyl, SkipAnimation.CoverFlow, SeekBarStyle.Squiggle, PlayerBackground.BlurredCover),
    ) { NowPlayingScreen(StyleLab.state(it, 0), NoOpPlayerActions, onCollapse = {}, style = shown, splitQueue = { Text("Queue") }) }

    @Test
    @Config(qualifiers = "w841dp-h673dp-land-hdpi")
    fun tabletop() = layout(
        "tabletop", PlayerStyle(CoverShape.Vinyl, SkipAnimation.CardDeck, SeekBarStyle.Liquid, PlayerBackground.Aurora),
    ) {
        val middle = with(LocalDensity.current) { 336.dp.roundToPx() }
        NowPlayingScreen(
            StyleLab.state(it, 1), NoOpPlayerActions, onCollapse = {}, style = shown,
            tabletopFold = IntRect(0, middle, Int.MAX_VALUE, middle),
        )
    }

    private var shown = PlayerStyle.Default

    /** The style reaches the cover, the seek bar and the background in every layout, light and dark. */
    private fun layout(name: String, style: PlayerStyle, screen: @Composable (List<Uri>) -> Unit) {
        val covers = StyleLab.covers()
        shown = style
        // From the start: a clock that runs by itself ends all endless motion.
        compose.mainClock.autoAdvance = false
        var dark by mutableStateOf(false)
        compose.setContent {
            PbmTheme(darkTheme = dark, dynamicColor = false) {
                CompositionLocalProvider(LocalWaveformSource provides WaveformSource { _, _ -> StyleLab.waveform }) { Surface { screen(covers) } }
            }
        }
        val frames = listOf(false, true).map {
            change { dark = it }
            compose.loadImages(compose.onRoot())
            compose.mainClock.advanceTimeBy(1_500)
            compose.onNodeWithTag(TURNTABLE_ARM_TAG, useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithContentDescription("Seek bar").assertIsDisplayed()
            name to compose.onRoot().bitmap()
        }
        StyleLab.sheet("layout-$name", frames, columns = 2, scale = 0.7f)
    }
}
