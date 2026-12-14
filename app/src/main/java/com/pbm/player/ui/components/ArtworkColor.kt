package com.pbm.player.ui.components

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The main color of an artwork, for tinting the screen around it the way Spotify, YouTube Music
 * and Apple Music do. Loads the picture through the app's image loader at a tiny size (cheap, and
 * cached like any other artwork) and keeps the previous color until the next one is ready, so a
 * song change can fade from one color to the other. Null until the first color is known, or when
 * there is no picture.
 */
@Composable
fun rememberArtworkColor(model: Any?): Color? {
    val context = LocalContext.current
    val color by produceState<Color?>(initialValue = null, model) {
        if (model == null) {
            value = null
            return@produceState
        }
        val request = artworkColorRequest(context, model)
        val result = SingletonImageLoader.get(context).execute(request)
        value = (result as? SuccessResult)?.let { success ->
            withContext(Dispatchers.Default) { dominantColor(success.image.toBitmap()) }
        }
    }
    return color
}

internal fun artworkColorRequest(context: Context, model: Any): ImageRequest = ImageRequest.Builder(context)
    .data(model)
    .size(SAMPLE_SIZE)
    .allowHardware(false)
    .memoryCacheKeyExtra(ARTWORK_CACHE_VARIANT, "tint")
    .build()

/**
 * The color a person would call the picture's color: the average of its pixels, weighted toward
 * saturated ones so a colorful cover on a white or black background isn't washed out to grey.
 * Null for an empty bitmap.
 */
fun dominantColor(bitmap: Bitmap): Color? {
    if (bitmap.width <= 0 || bitmap.height <= 0) return null
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    val hsv = FloatArray(3)
    var red = 0.0
    var green = 0.0
    var blue = 0.0
    var total = 0.0
    for (pixel in pixels) {
        if (android.graphics.Color.alpha(pixel) < 128) continue
        android.graphics.Color.colorToHSV(pixel, hsv)
        // Grey pixels still count a little, so all-grey covers stay grey rather than random.
        val weight = 0.05 + hsv[1] * hsv[2]
        red += android.graphics.Color.red(pixel) * weight
        green += android.graphics.Color.green(pixel) * weight
        blue += android.graphics.Color.blue(pixel) * weight
        total += weight
    }
    if (total == 0.0) return null
    return Color((red / total).roundToInt(), (green / total).roundToInt(), (blue / total).roundToInt())
}

private const val SAMPLE_SIZE = 24
