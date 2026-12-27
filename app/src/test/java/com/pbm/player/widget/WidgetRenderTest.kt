package com.pbm.player.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.graphics.createBitmap
import com.pbm.player.PbmApplication
import com.pbm.player.R
import com.pbm.player.data.Track
import com.pbm.player.ui.components.withRoundCorners
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws the widget in every shape to `app/build/screenshots/widget_*.png`, on Android 11 (PBM's colors) and 16. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetRenderTest {
    private val context = RuntimeEnvironment.getApplication()
    private val density = context.resources.displayMetrics.density
    private val song = Track("1", Uri.EMPTY, "Harbour Lights at Midnight", "The Paper Lanterns", "Tides")

    /** A made-up cover: a sun over waves. */
    private val cover: Bitmap = createBitmap(400, 400).also { bitmap ->
        with(Canvas(bitmap)) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(0f, 0f, 0f, 400f, Color.rgb(255, 170, 110), Color.rgb(90, 50, 130), Shader.TileMode.CLAMP)
            drawPaint(paint)
            paint.shader = null
            paint.color = Color.rgb(255, 235, 190)
            drawCircle(200f, 190f, 80f, paint)
            paint.color = Color.rgb(40, 40, 90)
            drawRect(0f, 250f, 400f, 400f, paint)
        }
    }.withRoundCorners()

    /** Sizes (in dp) of phones' home screens, from the smallest up. */
    private val sizes = listOf(
        110 to 48, 130 to 90, 170 to 60, 220 to 90, 250 to 48, 330 to 70, 370 to 105, 110 to 110, 140 to 120, 160 to 180, 250 to 160, 280 to 125, 290 to 200, 300 to 110, 300 to 130, 340 to 180, 180 to 220, 350 to 300,
        340 to 130, 350 to 190, 420 to 200, 276 to 220, 400 to 240, 450 to 300,
    )

    private fun render(width: Int, height: Int, state: PlayerWidgets.NowPlaying, cover: Bitmap?): View {
        val shape = PlayerWidgets.Shape.of(width, height)
        val parent = FrameLayout(context)
        val view = (context as PbmApplication).widgets.views(shape, state, cover).apply(context, parent)
        val (w, h) = (width * density).toInt() to (height * density).toInt()
        parent.addView(view, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        parent.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        parent.layout(0, 0, w, h)
        return parent
    }

    private fun drawAll(name: String) {
        val gap = (12 * density).toInt()
        val views = sizes.map { (width, height) -> render(width, height, PlayerWidgets.NowPlaying(song, true), cover) } +
            // With shuffle on and a heart.
            listOf(350 to 190, 276 to 220, 330 to 250).map { (width, height) ->
                render(width, height, PlayerWidgets.NowPlaying(song, false, shuffle = true, isFavorite = true), cover)
            } +
            render(330, 70, PlayerWidgets.NowPlaying(song.copy(artist = null), false), null) +
            render(330, 70, PlayerWidgets.NowPlaying(null, false), null) + render(160, 180, PlayerWidgets.NowPlaying(null, false), null)
        // In two columns on something like a wallpaper.
        val columns = listOf(views.filterIndexed { index, _ -> index % 2 == 0 }, views.filterIndexed { index, _ -> index % 2 == 1 })
        val columnWidth = views.maxOf { it.width } + gap
        val sheet = createBitmap(2 * columnWidth + gap, columns.maxOf { column -> column.sumOf { it.height + gap } } + gap)
        with(Canvas(sheet)) {
            drawColor(Color.rgb(120, 150, 150))
            columns.forEachIndexed { index, column ->
                var y = gap
                for (view in column) {
                    save()
                    translate((gap + index * columnWidth).toFloat(), y.toFloat())
                    view.draw(this)
                    restore()
                    y += view.height + gap
                }
            }
        }
        save(name, sheet)
    }

    private fun save(name: String, bitmap: Bitmap) {
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    @Config(sdk = [30], qualifiers = "w411dp-h891dp-xxhdpi")
    fun light() {
        drawAll("widget_light")
        // What the widget picker of older phones shows.
        val view = render(330, 70, PlayerWidgets.NowPlaying(song, true), cover)
        save("widget_preview", createBitmap(view.width, view.height).also { view.draw(Canvas(it)) })
    }

    @Test
    @Config(sdk = [30], qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun dark() = drawAll("widget_dark")

    @Test
    @Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
    fun wallpaperColors() = drawAll("widget_wallpaper_light")

    @Test
    @Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun wallpaperColorsInTheDark() = drawAll("widget_wallpaper_dark")

    @Test
    @Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
    fun nothingIsCutOffInAnySize() {
        for ((width, height) in sizes) {
            val widget = render(width, height, PlayerWidgets.NowPlaying(song, true), cover) as ViewGroup
            val parts = widget.descendants().filter { it !is ViewGroup && it.visibility != View.GONE }
            val places = parts.associateWith { part ->
                val name = "${context.resources.getResourceEntryName(part.id)} at $width x $height"
                val visible = Rect().also { assertTrue(name, part.getGlobalVisibleRect(it)) }
                assertEquals("$name is cut off", part.width to part.height, visible.width() to visible.height())
                // Where shuffle and the heart are shown, no button may be cramped.
                val smallest = when {
                    part is TextView -> 48 to 14
                    part is ImageButton && PlayerWidgets.Shape.of(width, height).extras -> 40 to 48
                    else -> 32 to 32
                }
                val size = part.width / density to part.height / density
                assertTrue("$name is $size", size.first >= smallest.first && size.second >= smallest.second)
                visible
            }
            assertTrue(parts.any { it.id == R.id.widget_play })
            assertEquals("at $width x $height", PlayerWidgets.Shape.of(width, height).extras, parts.any { it.id == R.id.widget_favorite })
            val overlaps = parts.flatMap { a -> parts.filter { b -> a !== b && Rect.intersects(places.getValue(a), places.getValue(b)) } }
            assertEquals("overlaps at $width x $height", emptyList<View>(), overlaps)
        }
    }

    /** The largest text that Android's settings offer. */
    @Test
    @Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi", fontScale = 2f)
    fun largeTextLeavesTheButtonsAlone() {
        for ((width, height) in sizes) {
            val widget = render(width, height, PlayerWidgets.NowPlaying(song, true), cover) as ViewGroup
            for (button in widget.descendants().filterIsInstance<ImageButton>().filter { it.visibility != View.GONE }) {
                val visible = Rect().also(button::getGlobalVisibleRect)
                assertEquals("at $width x $height", button.width to button.height, visible.width() to visible.height())
            }
        }
        drawAll("widget_large_text")
    }

    private fun ViewGroup.descendants(): List<View> = List(childCount, ::getChildAt).flatMap { child ->
        listOf(child) + if (child is ViewGroup) child.descendants() else emptyList()
    }
}
