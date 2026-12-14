package com.pbm.player.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import coil3.size.Scale
import com.pbm.player.data.ArtworkSource
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val ARTWORK_CACHE_VARIANT = "pbm#artwork-variant"

/** The sliding cover and its prefetch use the same crop, precision and bitmap cache entry. */
internal fun playerArtworkRequest(context: Context, model: Any): ImageRequest.Builder =
    ImageRequest.Builder(context)
        .data(model)
        .memoryCacheKeyExtra(ARTWORK_CACHE_VARIANT, "player-cover")
        .scale(Scale.FILL)
        .precision(Precision.INEXACT)
        .crossfade(false)

/** Warm the decoded artwork cache without composing extra pages in the player. */
@Composable
internal fun PreloadPlayerArtwork(models: List<ArtworkSource>, coverSize: IntSize) {
    if (coverSize.width <= 0 || coverSize.height <= 0) return
    val context = LocalContext.current
    // Leave other fetch slots free for the current and adjacent covers.
    val preloading = remember { Mutex() }
    for (model in models) {
        key(model) {
            // Keep work for an unchanged cover in flight as the lookahead window moves.
            LaunchedEffect(context, coverSize) {
                preloading.withLock {
                    val request = playerArtworkRequest(context, model).size(coverSize.width, coverSize.height).build()
                    SingletonImageLoader.get(context).execute(request)
                }
            }
        }
    }
}
