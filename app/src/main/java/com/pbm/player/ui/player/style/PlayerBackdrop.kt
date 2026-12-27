package com.pbm.player.ui.player.style

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.scale
import coil3.SingletonImageLoader
import coil3.request.SuccessResult
import coil3.toBitmap
import com.pbm.player.ui.components.artworkColorRequest
import com.pbm.player.ui.components.dominantColor
import com.pbm.player.ui.components.rememberArtworkColor
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What is behind the player, in the colors of the song's [artwork]; it fades from one song's to the
 * next. The song's details are in the lower half, or beside the cover while [detailsBeside]; with
 * [textEverywhere], there is as much text in the rest of it.
 */
@Composable
internal fun PlayerBackdrop(
    background: PlayerBackground,
    artwork: Any?,
    playing: Boolean,
    modifier: Modifier = Modifier,
    textEverywhere: Boolean = false,
    detailsBeside: () -> Boolean = { false },
) {
    val surface = MaterialTheme.colorScheme.surface
    when (background) {
        PlayerBackground.Plain -> Spacer(modifier.background(surface))
        PlayerBackground.Gradient -> {
            // Like Spotify and YouTube Music, the screen takes on the artwork's color. Read only
            // while drawing, so the fade doesn't recompose anything.
            val tint = animateColorAsState(
                rememberArtworkColor(artwork) ?: MaterialTheme.colorScheme.primaryContainer, tween(TINT_FADE_MS), label = "nowPlayingTint",
            )
            Spacer(
                modifier.background(surface).drawBehind {
                    drawRect(Brush.verticalGradient(listOf(tint.value.copy(alpha = TINT_ALPHA), surface)))
                },
            )
        }
        PlayerBackground.Aurora, PlayerBackground.BlurredCover -> MovingBackdrop(background, artwork, playing, modifier, textEverywhere, detailsBeside)
    }
}

/**
 * A background made from the [artwork] that moves while [playing]: the blurred cover itself or
 * drifting lights in its colors.
 *
 * A veil of the surface color lies over it, just strong enough for the text to stay readable on
 * this cover (see [veilFor]). It is stronger where the song's details are.
 */
@Composable
private fun MovingBackdrop(
    background: PlayerBackground,
    artwork: Any?,
    playing: Boolean,
    modifier: Modifier,
    textEverywhere: Boolean,
    detailsBeside: () -> Boolean,
) {
    val clock = rememberPlayClock(playing)
    val colors = rememberBackdropColors(artwork)
    val scheme = MaterialTheme.colorScheme
    val fallback = scheme.primaryContainer
    val (light, strong) = remember(colors, scheme, textEverywhere) {
        val behind = colors?.extremes ?: listOf(fallback)
        fun veil(text: Color) = veilFor(behind, scheme.surface, text)
        // Details have secondary text on them; the rest of the screen only the title bar's.
        val title = veil(scheme.onSurface)
        val details = maxOf(title, veil(scheme.onSurfaceVariant))
        (if (textEverywhere) details else title).coerceAtLeast(MIN_VEIL) to details.coerceAtLeast(DETAILS_VEIL)
    }
    val lightVeil = animateFloatAsState(light, tween(FADE_MS), label = "backdropVeil")
    val strongVeil = animateFloatAsState(strong, tween(FADE_MS), label = "backdropDetailsVeil")
    Box(modifier.background(scheme.surface)) {
        if (background == PlayerBackground.Aurora) {
            Aurora(colors?.lights, clock, Modifier.matchParentSize())
        } else {
            BlurredCover(colors, clock, Modifier.matchParentSize())
        }
        Spacer(
            Modifier.matchParentSize().drawBehind {
                val stops = Array(VEIL_STOPS + 1) { i ->
                    val at = i.toFloat() / VEIL_STOPS
                    at to scheme.surface.copy(alpha = lerp(lightVeil.value, strongVeil.value, ramp(at, 0.12f, 0.5f)))
                }
                val brush = when {
                    !detailsBeside() -> Brush.verticalGradient(*stops)
                    layoutDirection == LayoutDirection.Rtl -> Brush.horizontalGradient(*stops, startX = size.width, endX = 0f)
                    else -> Brush.horizontalGradient(*stops)
                }
                drawRect(brush)
            },
        )
    }
}

/**
 * How much of [surface] has to lie over every color of [behind] for [text] to have the contrast
 * that Android's accessibility guidelines ask for.
 */
internal fun veilFor(behind: List<Color>, surface: Color, text: Color): Float {
    val ink = text.luminance()
    fun readable(color: Color, veil: Float): Boolean {
        val ground = surface.copy(alpha = veil).compositeOver(color).luminance()
        return (maxOf(ink, ground) + 0.05f) / (minOf(ink, ground) + 0.05f) >= READABLE_CONTRAST
    }
    // Most colors are fine with what an earlier one needed, so this takes about one step each.
    var veil = 0f
    for (color in behind) while (veil < 1f && !readable(color, veil)) veil = (veil + 0.01f).coerceAtMost(1f)
    return veil
}

/**
 * What the backgrounds take from a cover: its four corners' colors, itself out of focus, and the
 * [extremes] of all the colors in either.
 */
internal class BackdropColors(val lights: List<Color>, val blurred: ImageBitmap, val extremes: List<Color>)

/** The [BackdropColors] of [artwork]; the last song's until they are ready, and null without a picture. */
@Composable
private fun rememberBackdropColors(artwork: Any?): BackdropColors? {
    val context = LocalContext.current
    var colors by remember { mutableStateOf<BackdropColors?>(null) }
    LaunchedEffect(artwork) {
        colors = artwork?.let {
            val result = SingletonImageLoader.get(context).execute(artworkColorRequest(context, it))
            (result as? SuccessResult)?.let { withContext(Dispatchers.Default) { backdropColors(result.image.toBitmap()) } }
        }
    }
    return colors
}

internal fun backdropColors(cover: Bitmap): BackdropColors? {
    val main = dominantColor(cover) ?: return null
    val w = max(1, cover.width / 2)
    val h = max(1, cover.height / 2)
    fun corner(x: Int, y: Int) = dominantColor(
        Bitmap.createBitmap(cover, (x * w).coerceAtMost(cover.width - w), (y * h).coerceAtMost(cover.height - h), w, h),
    ) ?: main
    val lights = listOf(corner(0, 0), corner(1, 0), corner(0, 1), corner(1, 1))
    val blurred = blurred(cover)
    return BackdropColors(lights, blurred.asImageBitmap(), extremes(blurred) + lights)
}

/**
 * The darkest and the lightest color of every small square of [picture]: text that can be read on
 * those can be read on the whole of it, and they are few enough to check on the main thread.
 */
private fun extremes(picture: Bitmap): List<Color> {
    val side = picture.width / EXTREMES_PER_ROW
    val square = IntArray(side * side)
    return List(EXTREMES_PER_ROW * EXTREMES_PER_ROW) { i ->
        picture.getPixels(square, 0, side, i % EXTREMES_PER_ROW * side, i / EXTREMES_PER_ROW * side, side, side)
        val colors = square.map(::Color)
        listOf(colors.minBy { it.luminance() }, colors.maxBy { it.luminance() })
    }.flatten()
}

/** Four soft lights wandering behind the player. */
@Composable
private fun Aurora(lights: List<Color>?, clock: PlayClock, modifier: Modifier) {
    val fallback = MaterialTheme.colorScheme.primaryContainer
    val shown = List(LIGHTS) { i ->
        animateColorAsState(lights?.get(i) ?: fallback, tween(FADE_MS), label = "auroraLight")
    }
    Spacer(
        modifier.clipToBounds().graphicsLayer().drawWithCache {
            val reach = max(size.width, size.height * 0.55f) * 0.72f
            val light = Brush.radialGradient(
                0f to Color.White.copy(alpha = 0.85f), 0.45f to Color.White.copy(alpha = 0.45f), 1f to Color.Transparent,
                center = Offset.Zero, radius = reach,
            )
            onDrawBehind {
                shown.forEachIndexed { i, color ->
                    val at = auroraLight(i, clock)
                    translate(size.width * at.x, size.height * at.y) {
                        drawCircle(light, reach, Offset.Zero, colorFilter = ColorFilter.tint(color.value, BlendMode.Modulate))
                    }
                }
            }
        },
    )
}

/** Where light [index] is, as a fraction of the screen. Each goes around at its own pace, so the pattern never repeats. */
private fun auroraLight(index: Int, clock: PlayClock): Offset {
    fun sway(period: Float, start: Float) = sin(2f * PI.toFloat() * (clock.phase(period) + start))
    return when (index) {
        0 -> Offset(0.12f + 0.20f * sway(13f, 0.00f), 0.10f + 0.10f * sway(17f, 0.20f))
        1 -> Offset(0.92f + 0.18f * sway(16f, 0.30f), 0.20f + 0.12f * sway(11f, 0.05f))
        2 -> Offset(0.10f + 0.24f * sway(19f, 0.55f), 0.52f + 0.10f * sway(14f, 0.40f))
        else -> Offset(0.88f + 0.20f * sway(12f, 0.80f), 0.62f + 0.12f * sway(18f, 0.65f))
    }
}

/** A blurred cover on its way in; without a picture, the plain surface color. */
private class BlurredLayer(val picture: ImageBitmap?) {
    val alpha = Animatable(0f)
}

/** The cover far out of focus, slowly swaying. */
@Composable
private fun BlurredCover(colors: BackdropColors?, clock: PlayClock, modifier: Modifier) {
    // Each song's fades in over the ones before, which also go on fading in: skipping quickly never makes it jump.
    val layers = remember { mutableStateListOf<BlurredLayer>() }
    val scope = rememberCoroutineScope()
    val surface = MaterialTheme.colorScheme.surface
    LaunchedEffect(colors) {
        if (colors?.blurred === layers.lastOrNull()?.picture) return@LaunchedEffect
        val layer = BlurredLayer(colors?.blurred).also { layers += it }
        scope.launch {
            layer.alpha.animateTo(1f, tween(FADE_MS))
            layers.removeRange(0, layers.indexOf(layer).coerceAtLeast(0))
        }
    }
    Spacer(
        modifier.clipToBounds().graphicsLayer().drawBehind {
            withTransform({
                rotate(5f * sin(2f * PI.toFloat() * clock.phase(23f)))
                val zoom = 1.28f + 0.10f * sin(2f * PI.toFloat() * clock.phase(17f))
                scale(zoom, zoom)
            }) {
                layers.forEach { layer ->
                    if (layer.picture != null) fill(layer.picture, layer.alpha.value) else drawRect(surface, alpha = layer.alpha.value)
                }
            }
        },
    )
}

private fun DrawScope.fill(image: ImageBitmap, alpha: Float) {
    val side = max(size.width, size.height)
    drawImage(
        image,
        dstOffset = IntOffset(((size.width - side) / 2f).roundToInt(), ((size.height - side) / 2f).roundToInt()),
        dstSize = IntSize(side.roundToInt(), side.roundToInt()),
        alpha = alpha,
    )
}

/**
 * A smooth, blurred copy of the tiny [cover]. Blurred here rather than by the system, which can do
 * it only from Android 12 on, and once per song rather than on every frame.
 */
internal fun blurred(cover: Bitmap): Bitmap {
    val side = BLURRED_SIDE
    val large = cover.scale(side, side)
    val pixels = IntArray(side * side)
    large.getPixels(pixels, 0, side, 0, 0, side, side)
    val channels = Array(3) { c -> FloatArray(side * side) { ((pixels[it] shr (16 - 8 * c)) and 0xFF).toFloat() } }
    // Three box blurs one after another look like a Gaussian one.
    for (channel in channels) repeat(3) {
        boxBlur(channel, side, alongRows = true)
        boxBlur(channel, side, alongRows = false)
    }
    for (i in pixels.indices) {
        pixels[i] = 0xFF shl 24 or (channels[0][i].roundToInt() shl 16) or (channels[1][i].roundToInt() shl 8) or channels[2][i].roundToInt()
    }
    return Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888)
}

private fun boxBlur(channel: FloatArray, side: Int, alongRows: Boolean) {
    val line = FloatArray(side)
    val step = if (alongRows) 1 else side
    for (row in 0 until side) {
        val start = if (alongRows) row * side else row
        for (i in 0 until side) line[i] = channel[start + i * step]
        var sum = 0f
        for (i in -BLUR_RADIUS..BLUR_RADIUS) sum += line[i.coerceIn(0, side - 1)]
        for (i in 0 until side) {
            channel[start + i * step] = sum / (2 * BLUR_RADIUS + 1)
            sum += line[(i + BLUR_RADIUS + 1).coerceAtMost(side - 1)] - line[(i - BLUR_RADIUS).coerceAtLeast(0)]
        }
    }
}

private const val LIGHTS = 4
private const val FADE_MS = 900
/** How long the background takes to fade to the next song's color. */
private const val TINT_FADE_MS = 600

/** Strength of the artwork color at the top of the screen; it fades into the surface below. */
private const val TINT_ALPHA = 0.5f

private const val VEIL_STOPS = 16
private const val MIN_VEIL = 0.10f
/** The least veil behind the details, for calm: the player's buttons and text are what matters there. */
private const val DETAILS_VEIL = 0.72f
/** The guidelines ask for 4.5; the rest is for the colors between the sampled ones. */
private const val READABLE_CONTRAST = 4.6f
/** The side the blurred cover is made at: it is blurred anyway, so small is enough, and quick. */
private const val BLURRED_SIDE = 96
/** Squares of the blurred cover per row, see [extremes]. */
private const val EXTREMES_PER_ROW = 16
private const val BLUR_RADIUS = 7
