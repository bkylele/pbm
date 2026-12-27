package com.pbm.player.ui.player.style

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.pbm.player.data.Waveform
import com.pbm.player.testing.NativeBuffersRule
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.random.Random

/** The moving outlines and backgrounds, checked by number. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class StyleDrawingTest {

    @get:Rule
    val nativeBuffers = NativeBuffersRule()

    /** Over a minute, frame by frame: the edge never leaves the cover's place (it would be cut off) or jumps. */
    @Test
    fun movingOutlinesStayInTheirPlaceAndNeverJump() {
        val size = Size(1000f, 1000f)
        val path = Path()
        val outlines = mapOf<String, (Double) -> Unit>(
            "wavy square" to { t -> wavySquare(path, size, (t / 1.6 % 1.0).toFloat(), 1f) },
            "cookie" to { t -> cookie(path, size, (t / 14 % 1.0).toFloat()) },
            "morphing" to { t -> morphing(path, size, t) },
        )
        for ((name, outline) in outlines) {
            var last: List<Float>? = null
            for (frame in 0..3_600) {
                outline(frame / 60.0)
                val bounds = path.getBounds()
                val edges = listOf(bounds.left, bounds.top, bounds.right, bounds.bottom)
                assertTrue("$name at frame $frame: $bounds", bounds.left >= -1f && bounds.top >= -1f && bounds.right <= 1001f && bounds.bottom <= 1001f)
                assertTrue("$name at frame $frame is too small: $bounds", bounds.width > 780f && bounds.height > 780f)
                last?.let { before ->
                    val moved = before.zip(edges).maxOf { (a, b) -> abs(a - b) }
                    assertTrue("$name jumped by $moved at frame $frame", moved < 14f)
                }
                last = edges
            }
        }
    }

    /** Skipping through songs, even before the last change has finished, never makes a bar jump. */
    @Test
    fun aSongsShapeFlowsIntoTheNextOnes() = runBlocking<Unit> {
        val frames = BroadcastFrameClock()
        var now = 0L
        val live = LiveWaveform()
        val loud = Waveform(FloatArray(160) { 1f })
        val odd = Waveform(FloatArray(160) { if (it % 40 < 20) 0.2f else 0.9f })
        fun bars() = List(80) { live.at((it + 0.5f) / 80) }
        var last = bars()
        var job: Job? = null
        for ((shape, frameCount) in listOf(loud to 70, odd to 12, loud to 9, null to 70, odd to 0)) {
            job?.cancelAndJoin()
            job = launch(frames, CoroutineStart.UNDISPATCHED) { live.show(shape) }
            repeat(frameCount) {
                now += 16_666_667
                frames.sendFrame(now)
                yield()
                val shown = bars()
                val moved = shown.zip(last).maxOf { (a, b) -> abs(a - b) }
                assertTrue("a bar jumped by $moved", moved < 0.25f)
                last = shown
            }
            if (frameCount == 70) for (at in listOf(0.1f, 0.5f, 0.9f)) assertEquals(shape?.at(at) ?: 0f, live.at(at), 0.001f)
        }
        job?.cancelAndJoin()
    }

    private fun cover(pixel: (Int, Int) -> Int) = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888).apply {
        for (x in 0 until 24) for (y in 0 until 24) setPixel(x, y, pixel(x, y))
    }

    private val covers = mapOf(
        "white" to cover { _, _ -> AndroidColor.WHITE },
        "black" to cover { _, _ -> AndroidColor.BLACK },
        "half black, half white" to cover { x, _ -> if (x < 12) AndroidColor.BLACK else AndroidColor.WHITE },
        "yellow and blue" to cover { x, y -> if (x + y < 24) 0xFFFFEE00.toInt() else 0xFF0011CC.toInt() },
        "checked" to cover { x, y -> if ((x + y) % 2 == 0) 0xFFFF2200.toInt() else 0xFF00FFCC.toInt() },
    )

    /** Blocks of a few random colors, from single pixels to half the cover. */
    private val randomCovers = Random(7).let { random ->
        List(60) { n ->
            val colors = IntArray(random.nextInt(1, 6)) { 0xFF000000.toInt() or random.nextInt(0x1000000) }
            val block = listOf(1, 3, 8, 12)[random.nextInt(4)]
            val blocks = IntArray(24 * 24) { colors.random(random) }
            "random $n" to cover { x, y -> blocks[y / block * 24 + x / block] }
        }
    }

    @Test
    fun textStaysReadableOverEveryBackground() {
        for ((name, cover) in covers.toList() + randomCovers) for (scheme in listOf(lightColorScheme(), darkColorScheme())) {
            val colors = checkNotNull(backdropColors(cover))
            for (text in listOf(scheme.onSurface, scheme.onSurfaceVariant)) {
                val veil = veilFor(colors.extremes, scheme.surface, text)
                val blurred = colors.blurred.asAndroidBitmap()
                val behind = colors.lights + List(96 * 96) { Color(blurred.getPixel(it % 96, it / 96)) }
                for (color in behind) {
                    val ground = scheme.surface.copy(alpha = veil).compositeOver(color)
                    val contrast = (maxOf(ground.luminance(), text.luminance()) + 0.05f) / (minOf(ground.luminance(), text.luminance()) + 0.05f)
                    assertTrue("$name cover: contrast $contrast", contrast >= 4.5f)
                }
            }
        }
    }

    @Test
    fun aCoverThatSuitsTheTextNeedsHardlyAnyVeil() {
        val scheme = lightColorScheme()
        assertEquals(0f, veilFor(listOf(Color.White), scheme.surface, scheme.onSurface), 0.02f)
        assertTrue(veilFor(listOf(Color.Black), scheme.surface, scheme.onSurface) > 0.4f)
    }

    @Test
    fun theBlurredCoverIsSmoothAndKeepsItsColors() {
        val blurred = blurred(covers.getValue("half black, half white"))
        for (x in 1 until blurred.width) {
            val step = abs(AndroidColor.red(blurred.getPixel(x, 48)) - AndroidColor.red(blurred.getPixel(x - 1, 48)))
            assertTrue("an edge is still visible at $x: $step", step <= 14)
        }
        assertTrue(AndroidColor.red(blurred.getPixel(2, 48)) < 12)
        assertTrue(AndroidColor.red(blurred.getPixel(93, 48)) > 243)
    }

    /** A window can be a few pixels wide for a moment, while a pane opens. */
    @Test
    fun aSeekBarCanHaveHardlyAnyRoom() {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).asImageBitmap()
        val look = SeekTrackLook().apply { energy = 1f; held = 1f; waveform = LiveWaveform(StyleLab.waveform) }
        for (style in SeekBarStyle.entries) for (width in listOf(0f, 1f, 5f, 20f, 40f)) for (played in listOf(0f, 0.5f, 1f)) {
            look.played = played
            CanvasDrawScope().draw(Density(2f), LayoutDirection.Ltr, Canvas(bitmap), Size(width, 48f)) { drawSeekTrack(style, look, Path()) }
        }
    }
}
