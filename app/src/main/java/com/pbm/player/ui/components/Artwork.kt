package com.pbm.player.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Album art. Shows the decoded [data] when present, otherwise a music-note
 * placeholder. Size and shape come from [modifier] (for example `Modifier.size(48.dp).clip(...)`).
 *
 * Extension point: swap the decoding for an image loader (Coil, Glide, ...) here once artwork
 * comes from more places than embedded bytes; callers do not change.
 */
@Composable
fun Artwork(
    model: Any?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val background = modifier.background(MaterialTheme.colorScheme.surfaceVariant)
    val data = model as? ByteArray
    if (data == null) {
        // Cheap path for list rows: no measuring or decoding needed.
        ArtworkPlaceholder(background, contentDescription)
        return
    }
    BoxWithConstraints(modifier = background, contentAlignment = Alignment.Center) {
        // Largest bounded side in pixels; unbounded layouts fall back to a sensible size.
        val targetPx = maxOf(
            if (constraints.hasBoundedWidth) constraints.maxWidth else 0,
            if (constraints.hasBoundedHeight) constraints.maxHeight else 0,
        ).takeIf { it > 0 } ?: FALLBACK_SIZE_PX
        val bitmap by produceState<ImageBitmap?>(initialValue = null, data, targetPx) {
            value = decodeSampled(data, targetPx)
        }
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            ArtworkPlaceholder(Modifier.fillMaxSize(), contentDescription)
        }
    }
}

@Composable
private fun ArtworkPlaceholder(modifier: Modifier, contentDescription: String?) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxSize(PLACEHOLDER_ICON_FRACTION),
        )
    }
}

private const val FALLBACK_SIZE_PX = 1024

/** The placeholder note's share of the artwork's size. */
private const val PLACEHOLDER_ICON_FRACTION = 0.4f

/** Decodes off the main thread, downsampled by powers of two while staying >= [targetPx]. */
private suspend fun decodeSampled(data: ByteArray, targetPx: Int): ImageBitmap? =
    withContext(Dispatchers.Default) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        val largest = maxOf(bounds.outWidth, bounds.outHeight)
        if (largest <= 0) return@withContext null
        var sample = 1
        while (largest / (sample * 2) >= targetPx) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(data, 0, data.size, options)?.asImageBitmap()
    }
