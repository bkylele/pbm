package com.pbm.player.ui.components

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ArtworkColorTest {

    private fun bitmap(width: Int, height: Int, color: (x: Int, y: Int) -> Int) =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            for (x in 0 until width) for (y in 0 until height) setPixel(x, y, color(x, y))
        }

    @Test
    fun aFlatCoverGivesItsColor() {
        val color = dominantColor(bitmap(8, 8) { _, _ -> android.graphics.Color.rgb(200, 30, 40) })!!
        assertEquals(Color(200, 30, 40).toArgb(), color.toArgb())
    }

    @Test
    fun aColorfulSpotOnWhiteIsNotWashedOut() {
        // A quarter red, the rest white: a plain average would be pale pink.
        val color = dominantColor(
            bitmap(8, 8) { x, y -> if (x < 4 && y < 4) android.graphics.Color.rgb(220, 20, 20) else android.graphics.Color.WHITE },
        )!!
        assertTrue("red dominates: $color", color.red > 0.8f && color.green < 0.5f && color.blue < 0.5f)
    }

    @Test
    fun greyStaysGreyAndTransparentIsIgnored() {
        val grey = dominantColor(bitmap(4, 4) { _, _ -> android.graphics.Color.rgb(90, 90, 90) })!!
        assertEquals(Color(90, 90, 90).toArgb(), grey.toArgb())
        assertNull(dominantColor(bitmap(4, 4) { _, _ -> android.graphics.Color.TRANSPARENT }))
    }
}
