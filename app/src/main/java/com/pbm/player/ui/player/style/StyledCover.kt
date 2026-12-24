package com.pbm.player.ui.player.style

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pbm.player.ui.components.Artwork
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The album cover [model] in its chosen [shape], filling a square and moving with [clock]. [shade]
 * darkens it (see [CoverPose.shade]) and [progress] is how much of the song has played, which a
 * cassette shows on its reels; both are read only while drawing.
 */
@Composable
internal fun StyledCover(
    shape: CoverShape,
    model: Any?,
    clock: PlayClock,
    modifier: Modifier = Modifier,
    shade: () -> Float = { 0f },
    progress: () -> Float = { 0f },
) {
    when (shape) {
        CoverShape.Rounded, CoverShape.Square, CoverShape.Circle ->
            Artwork(model, modifier.clip(shape.outline()).shaded(shade))

        CoverShape.WavySquare, CoverShape.Cookie, CoverShape.Morphing ->
            Artwork(model, modifier.clipToMovingOutline(shape, clock).shaded(shade))

        CoverShape.Vinyl -> VinylDisc(model, clock, modifier, shade)

        CoverShape.Sleeve -> Box(modifier) {
            // The record peeks out of its sleeve, and slides out further while playing.
            VinylDisc(
                model, clock,
                Modifier.align(Alignment.Center).fillMaxSize(SLEEVE_RECORD).graphicsLayer {
                    translationX = size.width / SLEEVE_RECORD * recordAt(clock)
                },
                shade,
            )
            Artwork(
                model,
                Modifier.align(Alignment.Center).fillMaxSize(SLEEVE)
                    .graphicsLayer { translationX = -size.width / SLEEVE * SLEEVE_LEFT }
                    .sleeveShadow(clock)
                    .clip(RoundedCornerShape(4.dp))
                    .shaded(shade)
                    .sleeveEdge(),
            )
        }

        CoverShape.CompactDisc -> CompactDisc(model, clock, modifier, shade)
        CoverShape.Cassette -> Cassette(model, clock, modifier, shade, progress)
    }
}

/**
 * What the cover's shadow follows. An edge that moves gets a shape just inside it, so that no
 * shadow fills its notches.
 */
internal fun CoverShape.outline(): Shape = when (this) {
    CoverShape.Rounded -> RoundedCornerShape(16.dp)
    CoverShape.Square -> RoundedCornerShape(2.dp)
    CoverShape.Circle, CoverShape.Vinyl, CoverShape.CompactDisc -> CircleShape
    CoverShape.Sleeve -> outline(cornerPercent = 1) { side ->
        val inset = side * (1f - SLEEVE) / 2f
        Rect(inset - side * SLEEVE_LEFT, inset, side - inset - side * SLEEVE_LEFT, side - inset)
    }
    CoverShape.Cassette -> outline(cornerPercent = 6) { side ->
        val height = side / CASSETTE_RATIO
        Rect(0f, (side - height) / 2f, side, (side + height) / 2f)
    }
    CoverShape.WavySquare -> outline(cornerPercent = 20) { side -> Rect(0f, 0f, side, side).deflate(side * 0.035f) }
    CoverShape.Cookie -> outline(cornerPercent = 50) { side -> Rect(0f, 0f, side, side).deflate(side * 0.04f) }
    CoverShape.Morphing -> outline(cornerPercent = 50) { side -> Rect(0f, 0f, side, side).deflate(side * 0.08f) }
}

private fun outline(cornerPercent: Int, bounds: (Float) -> Rect) = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val rect = bounds(size.minDimension)
        return Outline.Rounded(RoundRect(rect, CornerRadius(rect.minDimension * cornerPercent / 100f)))
    }
}

/** How far right of the middle the sleeve's record is, in cover widths. */
private fun recordAt(clock: PlayClock) = lerp(SLEEVE_PEEK, SLEEVE_OUT, smooth(clock.speed))

/** Darkens the content. Goes inside a clip, so only the cover itself gets darker. */
private fun Modifier.shaded(shade: () -> Float) = drawWithContent {
    drawContent()
    val dark = shade()
    if (dark > 0f) drawRect(Color.Black, alpha = dark.coerceAtMost(1f))
}

private fun Modifier.clipToMovingOutline(shape: CoverShape, clock: PlayClock) = drawWithCache {
    val outline = Path()
    onDrawWithContent {
        outline.moveTo(shape, size, clock)
        clipPath(outline) { this@onDrawWithContent.drawContent() }
    }
}

/** Rebuilds this path as the outline [shape] has at the [clock]'s time. */
private fun Path.moveTo(shape: CoverShape, size: Size, clock: PlayClock) = when (shape) {
    CoverShape.Cookie -> cookie(this, size, clock.phase(COOKIE_TURN_SECONDS))
    CoverShape.Morphing -> morphing(this, size, clock.seconds)
    else -> wavySquare(this, size, clock.phase(WAVE_SECONDS), clock.speed)
}

/** A black record with the cover as its label. The label turns; the light on the grooves doesn't. */
@Composable
private fun VinylDisc(model: Any?, clock: PlayClock, modifier: Modifier, shade: () -> Float) {
    Box(modifier.clip(CircleShape).vinyl(clock).shaded(shade), contentAlignment = Alignment.Center) {
        Artwork(
            model,
            Modifier.fillMaxSize(VINYL_LABEL)
                .graphicsLayer { rotationZ = clock.angle(VINYL_DEGREES_PER_SECOND) }
                .clip(CircleShape),
        )
    }
}

private fun Modifier.vinyl(clock: PlayClock) = drawWithCache {
    val radius = size.minDimension / 2f
    val grooves = vinylGrooves(radius)
    val light = Brush.sweepGradient(*reflections(Color.White, 0.30f), center = size.center)
    onDrawWithContent {
        drawCircle(grooves)
        // No record is perfectly flat: the reflection sways a little as it turns.
        rotate(if (clock.speed == 0f) 0f else 3f * clock.speed * sin(2f * PI.toFloat() * clock.phase(3f))) { drawCircle(light) }
        drawContent()
        drawCircle(Color.Black.copy(alpha = 0.35f), radius * VINYL_LABEL, style = Stroke(radius * 0.012f))
        drawCircle(Color(0xFF101012), radius * 0.028f)
        drawCircle(Color.White.copy(alpha = 0.35f), radius * 0.028f, style = Stroke(radius * 0.006f))
    }
}

/** The record's surface in one gradient, which is far cheaper to draw than a hundred thin rings. */
private fun CacheDrawScope.vinylGrooves(radius: Float): Brush {
    val dark = Color(0xFF111114)
    val lit = Color(0xFF2A2A30)
    val stops = buildList {
        add(0f to dark)
        val inner = VINYL_LABEL + 0.03f
        val rings = 34
        for (i in 0..rings) {
            val at = inner + (0.965f - inner) * i / rings
            // A wider dark band every so often: the gap between two songs.
            add(at to if (i % 2 == 0 || i % 11 in 8..9) dark else lit)
        }
        add(0.975f to dark)
        add(0.99f to Color(0xFF3A3A42))
        add(1f to dark)
    }
    return Brush.radialGradient(*stops.toTypedArray(), center = size.center, radius = radius)
}

/** Two opposite fans of light, as on any round, shiny disc. */
private fun reflections(color: Color, strength: Float): Array<Pair<Float, Color>> {
    val none = color.copy(alpha = 0f)
    val bright = color.copy(alpha = strength)
    val dim = color.copy(alpha = strength * 0.35f)
    return arrayOf(
        0f to none, 0.06f to dim, 0.125f to bright, 0.19f to dim, 0.25f to none,
        0.5f to none, 0.56f to dim, 0.625f to bright, 0.69f to dim, 0.75f to none, 1f to none,
    )
}

/** The cover printed on a CD, with its clear middle and a rainbow that stays put as it turns. */
@Composable
private fun CompactDisc(model: Any?, clock: PlayClock, modifier: Modifier, shade: () -> Float) {
    Box(modifier.clip(DiscWithHole).compactDisc().shaded(shade)) {
        Artwork(model, Modifier.fillMaxSize().graphicsLayer { rotationZ = clock.angle(CD_DEGREES_PER_SECOND) })
    }
}

private val DiscWithHole = GenericShape { size, _ ->
    fillType = PathFillType.EvenOdd
    addOval(Rect(Offset.Zero, size))
    addOval(Rect(size.center, size.minDimension / 2f * CD_HOLE))
}

private fun Modifier.compactDisc() = drawWithCache {
    val radius = size.minDimension / 2f
    val rainbow = Brush.sweepGradient(*rainbow(), center = size.center)
    onDrawWithContent {
        drawContent()
        drawCircle(rainbow)
        // The clear plastic around the hole.
        drawCircle(Color(0xFFE8EAF0).copy(alpha = 0.82f), radius * 0.29f)
        drawCircle(rainbow, radius * 0.29f)
        drawCircle(Color.White.copy(alpha = 0.8f), radius * 0.29f, style = Stroke(radius * 0.012f))
        drawCircle(Color.Black.copy(alpha = 0.18f), radius * 0.21f, style = Stroke(radius * 0.01f))
        drawCircle(Color.Black.copy(alpha = 0.35f), radius * CD_HOLE, style = Stroke(radius * 0.02f))
        drawCircle(Color.White.copy(alpha = 0.45f), radius * 0.992f, style = Stroke(radius * 0.016f))
    }
}

private fun rainbow(): Array<Pair<Float, Color>> {
    val hues = listOf(0xFFFF5F6D, 0xFFFFD166, 0xFF7CF29C, 0xFF66D9FF, 0xFFB388FF).map { Color(it).copy(alpha = 0.42f) }
    fun fan(start: Float) = buildList {
        add(start to hues.first().copy(alpha = 0f))
        hues.forEachIndexed { i, hue -> add(start + 0.03f + 0.03f * i to hue) }
        add(start + 0.18f to hues.last().copy(alpha = 0f))
    }
    return (listOf(0f to Color.Transparent) + fan(0.05f) + fan(0.55f) + (1f to Color.Transparent)).toTypedArray()
}

/** A cassette with the cover on its label. The reels turn, and the tape moves over with the song. */
@Composable
private fun Cassette(model: Any?, clock: PlayClock, modifier: Modifier, shade: () -> Float, progress: () -> Float) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(CASSETTE_RATIO)
                .clip(RoundedCornerShape(percent = 6))
                .cassette(clock, progress)
                .shaded(shade),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(Modifier.fillMaxHeight(0.80f).fillMaxWidth(0.90f), contentAlignment = Alignment.BottomCenter) {
                Artwork(model, Modifier.fillMaxHeight(0.92f).fillMaxWidth().clip(RoundedCornerShape(8.dp)))
            }
        }
    }
}

private fun Modifier.cassette(clock: PlayClock, progress: () -> Float) = drawWithCache {
    val w = size.width
    val h = size.height
    val shell = Brush.verticalGradient(listOf(Color(0xFF3B3D46), Color(0xFF24252C)))
    val window = Rect(Offset(w * 0.21f, h * 0.31f), Size(w * 0.58f, h * 0.30f))
    val windowPath = Path().apply { addRoundRect(RoundRect(window, CornerRadius(window.height / 2f))) }
    val foot = Path().apply {
        moveTo(w * 0.20f, h)
        lineTo(w * 0.235f, h * 0.85f)
        lineTo(w * 0.765f, h * 0.85f)
        lineTo(w * 0.80f, h)
        close()
    }
    val left = Offset(window.left + window.height / 2f, window.center.y)
    val right = Offset(window.right - window.height / 2f, window.center.y)
    val hub = window.height * 0.40f
    onDrawWithContent {
        drawRect(shell)
        drawPath(foot, Color(0xFF1A1B20))
        drawPath(foot, Color.White.copy(alpha = 0.10f), style = Stroke(w * 0.004f))
        for (x in floatArrayOf(0.045f, 0.955f)) for (y in floatArrayOf(0.07f, 0.93f)) screw(Offset(w * x, h * y), h * 0.022f)
        drawCircle(Color.Black.copy(alpha = 0.6f), h * 0.022f, Offset(w * 0.33f, h * 0.93f))
        drawCircle(Color.Black.copy(alpha = 0.6f), h * 0.022f, Offset(w * 0.67f, h * 0.93f))
        drawContent()
        // The window over the label, with the tape wound on both reels behind it.
        drawPath(windowPath, Color(0xFF17181C))
        clipPath(windowPath) {
            val played = progress().coerceIn(0f, 1f)
            // The tape's area, not its radius, moves from one reel to the other.
            val full = window.height * 1.15f
            fun wound(share: Float) = sqrt(hub * hub + share * (full * full - hub * hub))
            drawCircle(TapeColor, wound(1f - played), left)
            drawCircle(TapeColor, wound(played), right)
            drawCircle(Color.White.copy(alpha = 0.07f), wound(1f - played), left, style = Stroke(w * 0.004f))
            drawCircle(Color.White.copy(alpha = 0.07f), wound(played), right, style = Stroke(w * 0.004f))
        }
        val turned = clock.angle(REEL_DEGREES_PER_SECOND)
        reel(left, hub, -turned)
        reel(right, hub, -turned - 20f)
        drawPath(windowPath, Color.White.copy(alpha = 0.35f), style = Stroke(w * 0.006f))
        // Light on the shell's edge, which also sets it off from a dark background.
        drawRoundRect(Color.White.copy(alpha = 0.22f), cornerRadius = CornerRadius(h * 0.06f), style = Stroke(w * 0.010f))
    }
}

private fun DrawScope.screw(at: Offset, radius: Float) {
    drawCircle(Color(0xFF6B6E7A), radius, at)
    drawLine(Color.Black.copy(alpha = 0.5f), at - Offset(radius * 0.6f, 0f), at + Offset(radius * 0.6f, 0f), radius * 0.35f)
}

/** A white hub with teeth, turned by [degrees]. */
private fun DrawScope.reel(center: Offset, radius: Float, degrees: Float) {
    drawCircle(Color(0xFFF2F2F5), radius, center)
    drawCircle(Color(0xFF17181C), radius * 0.62f, center)
    rotate(degrees, center) {
        for (i in 0 until 6) rotate(60f * i, center) {
            drawLine(Color(0xFFF2F2F5), center - Offset(0f, radius * 0.75f), center - Offset(0f, radius * 0.36f), radius * 0.2f, StrokeCap.Round)
        }
    }
}

/** The soft shadow the sleeve casts on the record sticking out behind it, and only there. */
private fun Modifier.sleeveShadow(clock: PlayClock) = drawWithCache {
    val cover = size.width / SLEEVE
    val reach = cover * 0.04f
    val shadow = Brush.horizontalGradient(
        listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent), startX = size.width, endX = size.width + reach,
    )
    val record = Path()
    onDrawBehind {
        record.rewind()
        record.addOval(Rect(size.center + Offset(cover * (SLEEVE_LEFT + recordAt(clock)), 0f), cover * SLEEVE_RECORD / 2f))
        clipPath(record) { drawRect(shadow, Offset(size.width, 0f), Size(reach, size.height)) }
    }
}

/** The opening on the right of the sleeve. */
private fun Modifier.sleeveEdge() = drawWithCache {
    val edge = Brush.horizontalGradient(
        0f to Color.White.copy(alpha = 0.22f), 0.02f to Color.Transparent,
        0.955f to Color.Transparent, 0.965f to Color.Black.copy(alpha = 0.25f), 0.975f to Color.White.copy(alpha = 0.16f), 1f to Color.Transparent,
    )
    onDrawWithContent { drawContent(); drawRect(edge) }
}

/**
 * The turntable's arm, over the record in a square the size of the cover. [down] is 0 while it
 * rests beside the record and 1 with the needle in the groove; as a song plays ([progress]) it
 * travels towards the label.
 */
internal fun Modifier.tonearm(down: () -> Float, progress: () -> Float) = drawWithCache {
    val w = size.minDimension
    val pivot = Offset(w * ARM_PIVOT_X, w * ARM_PIVOT_Y)
    val center = size.center
    val reach = hypot(center.x - pivot.x, center.y - pivot.y)
    val length = w * ARM_LENGTH
    val toCenter = atan2(center.y - pivot.y, center.x - pivot.x)
    // The arm's angle for the needle to be at this distance from the record's middle.
    fun angleAt(radius: Float) =
        toCenter - acos(((length * length + reach * reach - radius * radius) / (2f * length * reach)).coerceIn(-1f, 1f))
    val outside = angleAt(w * 0.545f)
    val first = angleAt(w * 0.468f)
    val last = angleAt(w * (VINYL_LABEL / 2f + 0.035f))
    val metal = Color(0xFFD9DBE2)
    onDrawWithContent {
        drawContent()
        val playing = down()
        val angle = lerp(outside, lerp(first, last, progress().coerceIn(0f, 1f)), playing)
        // Lifted a little off the record while it moves, so its shadow falls further away.
        val height = w * lerp(0.022f, 0.008f, playing)
        val direction = Offset(cos(angle), sin(angle))
        drawArm(pivot + Offset(-height * 0.4f, height), direction, length, w, Color.Black.copy(alpha = 0.28f), null)
        drawCircle(Color(0xFF4A4D57), w * 0.052f, pivot)
        drawCircle(Color(0xFF8C909C), w * 0.052f, pivot, style = Stroke(w * 0.006f))
        drawArm(pivot, direction, length, w, metal, Color(0xFF6B6F7B))
        drawCircle(metal, w * 0.026f, pivot)
        drawCircle(Color(0xFF6B6F7B), w * 0.010f, pivot)
    }
}

private fun DrawScope.drawArm(pivot: Offset, direction: Offset, length: Float, w: Float, color: Color, edge: Color?) {
    val across = Offset(-direction.y, direction.x)
    val head = pivot + direction * (length * 0.86f)
    val tip = pivot + direction * length
    val back = pivot - direction * (length * 0.13f)
    if (edge != null) drawLine(edge, back, head, w * 0.019f, StrokeCap.Round)
    drawLine(color, back, head, w * 0.013f, StrokeCap.Round)
    // The counterweight, then the head shell, turned in slightly like the real thing.
    drawLine(edge ?: color, pivot - direction * (length * 0.09f), back, w * 0.042f, StrokeCap.Butt)
    drawLine(edge ?: color, head, tip + across * (w * 0.012f), w * 0.040f, StrokeCap.Round)
    if (edge != null) drawLine(Color(0xFF2B2D34), head, tip + across * (w * 0.012f), w * 0.028f, StrokeCap.Round)
}

private val Size.center get() = Offset(width / 2f, height / 2f)

private val TapeColor = Color(0xFF5A4238)

private const val VINYL_LABEL = 0.56f
private const val VINYL_DEGREES_PER_SECOND = 120f
private const val CD_DEGREES_PER_SECOND = 150f
private const val CD_HOLE = 0.11f
private const val REEL_DEGREES_PER_SECOND = 110f
private const val CASSETTE_RATIO = 1.45f

/** The sizes of the sleeve and its record, and where they are from the middle, in cover widths. */
private const val SLEEVE = 0.76f
private const val SLEEVE_RECORD = 0.73f
private const val SLEEVE_LEFT = 0.09f
private const val SLEEVE_PEEK = 0.01f
private const val SLEEVE_OUT = 0.135f

private const val COOKIE_TURN_SECONDS = 14f
private const val WAVE_SECONDS = 1.6f

private const val ARM_PIVOT_X = 0.945f
private const val ARM_PIVOT_Y = 0.055f
private const val ARM_LENGTH = 0.60f
