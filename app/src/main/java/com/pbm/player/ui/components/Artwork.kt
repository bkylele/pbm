package com.pbm.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.size.Scale
import coil3.request.ImageRequest
import coil3.request.crossfade

/**
 * Album art. Shows the picture for [model] once loaded, and a music-note placeholder while
 * loading, when loading fails and when [model] is null. [model] is an `ArtworkSource`, encoded
 * image bytes, an `android.net.Uri` of an image, or null. Size and shape come from [modifier]
 * (for example `Modifier.size(48.dp).clip(...)`). Set [crossfade] to false during card-style
 * transitions so a retained image doesn't flash through a second crossfade when its layer moves.
 *
 * Loading goes through the app's Coil loader (see ArtworkLoader.kt): off the main thread, cached
 * in memory, decoded at the displayed size and cancelled when the row leaves the screen.
 */
@Composable
fun Artwork(
    model: Any?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    crossfade: Boolean = true,
) {
    val background = modifier.background(MaterialTheme.colorScheme.surfaceVariant)
    if (model == null) {
        // Cheap path for list rows: no image request at all.
        ArtworkPlaceholder(background, contentDescription)
        return
    }
    val context = LocalContext.current
    val imageModel = if (crossfade) model else remember(model) {
        ImageRequest.Builder(context).data(model).crossfade(false).build()
    }
    Box(background) {
        // The placeholder sits underneath instead of using AsyncImage's placeholder painters:
        // nothing is drawn over it until an image arrives, and it also covers loading errors.
        ArtworkPlaceholder(Modifier.matchParentSize(), contentDescription = null)
        // Plain AsyncImage rather than SubcomposeAsyncImage, which is slow in long lazy lists.
        AsyncImage(
            model = imageModel,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
        )
    }
}

/** Starts a cacheable image request without adding another visible artwork layer. */
@Composable
fun PreloadArtwork(model: Any?, sizePx: Int) {
    if (model == null || sizePx <= 1) return
    val context = LocalContext.current
    val imageLoader = SingletonImageLoader.get(context)
    LaunchedEffect(model, sizePx, imageLoader) {
        imageLoader.enqueue(
            ImageRequest.Builder(context)
                .data(model)
                .size(sizePx, sizePx)
                .scale(Scale.FILL)
                .build(),
        )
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

/** The placeholder note's share of the artwork's size. */
private const val PLACEHOLDER_ICON_FRACTION = 0.4f
