package com.pbm.player.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import coil3.SingletonImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.useExistingImageAsPlaceholder
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import coil3.size.Scale
import com.pbm.player.data.ArtworkSource
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val ARTWORK_CACHE_VARIANT = "pbm#artwork-variant"

/**
 * The sliding cover and its prefetch use the same crop, precision and bitmap cache entry. With a
 * [size] (see [playerArtworkSize]) the picture is decoded for it; without one, for the size the
 * cover is first laid out at, and it stays that size if the cover grows.
 */
@OptIn(ExperimentalCoilApi::class)
internal fun playerArtworkRequest(context: Context, model: Any, size: IntSize = IntSize.Zero): ImageRequest.Builder =
    ImageRequest.Builder(context)
        .data(model)
        .memoryCacheKeyExtra(ARTWORK_CACHE_VARIANT, "player-cover")
        .scale(Scale.FILL)
        .precision(Precision.INEXACT)
        .crossfade(false)
        // A larger size decodes the picture again; the smaller one stays on screen until then.
        .useExistingImageAsPlaceholder(true)
        .apply { if (size.width > 0 && size.height > 0) size(size.width, size.height) }

/**
 * The size to decode a cover laid out at [coverSize]: rounded up to a multiple of
 * [PLAYER_ARTWORK_SIZE_STEP] px, so a cover being resized (the unfolded player's pane) is decoded
 * again only now and then, and never shown stretched. Zero until the cover has been measured.
 */
internal fun playerArtworkSize(coverSize: IntSize): IntSize {
    fun roundUp(px: Int) = (px + PLAYER_ARTWORK_SIZE_STEP - 1) / PLAYER_ARTWORK_SIZE_STEP * PLAYER_ARTWORK_SIZE_STEP
    return if (coverSize.width <= 0 || coverSize.height <= 0) IntSize.Zero else IntSize(roundUp(coverSize.width), roundUp(coverSize.height))
}

/** Warm the decoded artwork cache at [size] (from [playerArtworkSize]) without composing extra pages in the player. */
@Composable
internal fun PreloadPlayerArtwork(models: List<ArtworkSource>, size: IntSize) {
    if (size.width <= 0 || size.height <= 0) return
    val context = LocalContext.current
    // Leave other fetch slots free for the current and adjacent covers.
    val preloading = remember { Mutex() }
    for (model in models) {
        key(model) {
            // Keep work for an unchanged cover in flight as the lookahead window moves.
            LaunchedEffect(context, size) {
                preloading.withLock {
                    SingletonImageLoader.get(context).execute(playerArtworkRequest(context, model, size).build())
                }
            }
        }
    }
}

private const val PLAYER_ARTWORK_SIZE_STEP = 256
