package com.pbm.player.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Scale
import coil3.toBitmap
import com.pbm.player.data.Track

// Covers for other apps to show: the car's screen and the home screen.

/** The song's cover, up to [px] pixels wide and high, or null if it has none. */
internal suspend fun Track.loadCover(context: Context, px: Int): Bitmap? {
    val request = ImageRequest.Builder(context)
        .data(artwork)
        .size(px)
        .scale(Scale.FILL)
        .allowHardware(false) // Others read its pixels.
        .build()
    return (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
}

/** The middle square of the picture, with round corners. */
internal fun Bitmap.withRoundCorners(): Bitmap {
    val size = minOf(width, height)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = BitmapShader(this, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    return createBitmap(size, size).also { result ->
        with(Canvas(result)) {
            val (left, top) = (width - size) / 2f to (height - size) / 2f
            translate(-left, -top)
            drawRoundRect(left, top, left + size, top + size, size * CORNER, size * CORNER, paint)
        }
    }
}

private const val CORNER = 0.1f
