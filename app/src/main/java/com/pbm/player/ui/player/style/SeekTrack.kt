package com.pbm.player.ui.player.style

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pbm.player.data.Waveform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/** What a seek bar shows at one moment. Everything runs from 0 to 1 unless noted. */
internal class SeekTrackLook {
    /** How much of the song has played. */
    var played = 0f
    /** Seconds the music has moved it (see [PlayClock]). */
    var seconds = 0.0
    /** How lively it is: 0 when paused. */
    var energy = 0f
    /** How firmly it is held by a finger. May swing past both ends when let go. */
    var held = 0f
    /** The song's own shape, for [SeekBarStyle.Waveform]. */
    var waveform: LiveWaveform? = null
    var active = Color.Unspecified
    var inactive = Color.Unspecified
}

/** The song's shape in the seek bar. It flows into the next song's, bar by bar from the left. */
@Stable
internal class LiveWaveform(waveform: Waveform? = null) {
    private var from = FloatArray(1)
    private var to by mutableStateOf(waveform)
    private val progress = Animatable(1f)

    /** How far the bar at [along] has come on its way to its new height. */
    private fun stage(along: Float) = overshoot(smooth((progress.value * 1.6f - along * 0.6f).coerceIn(0f, 1f)))

    fun at(along: Float): Float =
        lerp(from[(along * from.lastIndex).roundToInt()], to?.at(along) ?: 0f, stage(along)).coerceAtLeast(0f)

    /** 1 while the shape isn't known. */
    fun waiting(along: Float): Float = stage(along).coerceIn(0f, 1f).let { if (to == null) it else 1f - it }

    suspend fun show(waveform: Waveform?) {
        if (waveform === to) return
        // From wherever it is now, so skipping quickly through songs doesn't make it jump.
        from = FloatArray(FROM_LEVELS) { at(it / (FROM_LEVELS - 1f)) }
        to = waveform
        progress.snapTo(0f)
        progress.animateTo(1f, tween(GROW_MS, easing = LinearEasing))
    }

    private companion object {
        const val FROM_LEVELS = 160
    }
}

/** Remember it outside of what changes with the song, so the old shape is there to flow into the new one. */
@Composable
internal fun rememberLiveWaveform(waveform: Waveform?): LiveWaveform {
    val live = remember { LiveWaveform() }
    LaunchedEffect(waveform) { live.show(waveform) }
    return live
}

/** What moves the seek bar while music plays. Like the waveform, it outlives the song: the waves roll on into the next one. */
@Composable
internal fun rememberSeekClock(style: SeekBarStyle, playing: Boolean): PlayClock =
    rememberPlayClock(playing, enabled = style != SeekBarStyle.Standard && style != SeekBarStyle.Slim)

/**
 * The seek bar's track and handle in one drawing, for every style but [SeekBarStyle.Standard].
 * [played] and the motion are read only while drawing, in a layer of its own, so a frame redraws
 * this strip and nothing else.
 */
@Composable
internal fun StyledSeekTrack(
    style: SeekBarStyle,
    played: () -> Float,
    clock: PlayClock,
    held: Boolean,
    waveform: LiveWaveform?,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val hold by animateFloatAsState(if (held) 1f else 0f, style.holdMotion(held), label = "seekHeld")
    val look = remember { SeekTrackLook() }
    val path = remember { Path() }
    val colors = MaterialTheme.colorScheme
    Spacer(
        modifier
            .fillMaxWidth()
            .height(SEEK_TRACK_HEIGHT)
            .graphicsLayer()
            .drawBehind {
                look.played = played().coerceIn(0f, 1f)
                look.seconds = clock.seconds
                look.energy = clock.speed
                look.held = hold
                look.waveform = waveform
                look.active = if (enabled) colors.primary else colors.onSurface.copy(alpha = 0.38f)
                look.inactive = colors.onSurface.copy(alpha = if (enabled) TRACK_ALPHA else 0.12f)
                scale(scaleX = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, scaleY = 1f) {
                    drawSeekTrack(style, look, path)
                }
            },
    )
}

/** How the track answers a finger: a plucked string swings on after it is let go. */
private fun SeekBarStyle.holdMotion(held: Boolean): AnimationSpec<Float> = when {
    this != SeekBarStyle.GuitarString -> spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)
    held -> spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium)
    else -> spring(dampingRatio = 0.07f, stiffness = 1_600f, visibilityThreshold = 0.004f)
}

/** Draws [look] in the whole width, centered in the height. [path] is scratch space. */
internal fun DrawScope.drawSeekTrack(style: SeekBarStyle, look: SeekTrackLook, path: Path) = when (style) {
    SeekBarStyle.Standard -> drawStandard(look)
    SeekBarStyle.Slim -> drawSlim(look, path)
    SeekBarStyle.Squiggle -> drawSquiggle(look, path)
    SeekBarStyle.Waveform -> drawWaveform(look)
    SeekBarStyle.Dots -> drawDots(look)
    SeekBarStyle.Liquid -> drawLiquid(look, path)
    SeekBarStyle.GuitarString -> drawString(look, path)
}

/** A picture of Material's own slider, for the settings; the player uses the real one. */
private fun DrawScope.drawStandard(look: SeekTrackLook) {
    val middle = size.height / 2f
    val height = 16.dp.toPx()
    val gap = 8.dp.toPx()
    val head = size.width * look.played
    val corner = CornerRadius(height / 2f)
    drawRoundRect(look.active, Offset(0f, middle - height / 2f), Size((head - gap).coerceAtLeast(0f), height), corner)
    drawRoundRect(look.inactive, Offset(head + gap, middle - height / 2f), Size((size.width - head - gap).coerceAtLeast(0f), height), corner)
    drawLine(look.active, Offset(head, middle - 20.dp.toPx()), Offset(head, middle + 20.dp.toPx()), 4.dp.toPx(), StrokeCap.Round)
}

/** A thin line with a small knob; both swell under the finger. */
private fun DrawScope.drawSlim(look: SeekTrackLook, path: Path) {
    val middle = size.height / 2f
    val height = lerp(5.dp.toPx(), 12.dp.toPx(), look.held)
    val corner = CornerRadius(height / 2f)
    val head = size.width * look.played
    drawRoundRect(look.inactive, Offset(0f, middle - height / 2f), Size(size.width, height), corner)
    clipPath(path.capsule(size.width, height, middle)) { drawRect(look.active, Offset(0f, middle - height / 2f), Size(head, height)) }
    val knob = lerp(6.5.dp.toPx(), 11.dp.toPx(), look.held)
    drawCircle(look.active, knob, Offset(inside(head, knob), middle))
}

/** [x], or as close to it as a handle of this [radius] can be without sticking out of the track. */
private fun DrawScope.inside(x: Float, radius: Float) = x.coerceAtMost(size.width - radius).coerceAtLeast(radius)

/** Makes this path the outline of a bar over the whole width with round ends. */
private fun Path.capsule(width: Float, height: Float, middle: Float): Path = apply {
    rewind()
    addRoundRect(RoundRect(0f, middle - height / 2f, width, middle + height / 2f, CornerRadius(height / 2f)))
}

/** The played part is a wave that runs along while music plays and lies flat when it doesn't. */
private fun DrawScope.drawSquiggle(look: SeekTrackLook, path: Path) {
    val middle = size.height / 2f
    val stroke = 4.dp.toPx()
    val start = stroke / 2f
    val end = size.width - stroke / 2f
    val head = lerp(start, end, look.played)
    val wavelength = 26.dp.toPx()
    val height = 5.dp.toPx() * look.energy * (1f - look.held).coerceIn(0f, 1f)
    val phase = (look.seconds * 0.9 % 1.0).toFloat()
    val gap = 6.dp.toPx() + stroke
    if (head + gap < end) drawLine(look.inactive, Offset(head + gap, middle), Offset(end, middle), stroke, StrokeCap.Round)
    path.rewind()
    path.moveTo(start, middle)
    val step = 2.dp.toPx()
    val last = head - gap
    var x = start
    while (x < last) {
        x = (x + step).coerceAtMost(last)
        // The wave rises from the left end and calms down towards the handle.
        val room = ramp(x, start, start + wavelength * 0.8f) * ramp(last - x, 0f, wavelength * 0.8f)
        path.lineTo(x, middle + height * room * sin(TAU * (x / wavelength - phase)))
    }
    if (last > start) drawPath(path, look.active, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    val handle = lerp(24.dp.toPx(), 36.dp.toPx(), look.held)
    drawLine(look.active, Offset(head, middle - handle / 2f + stroke / 2f), Offset(head, middle + handle / 2f - stroke / 2f), stroke * 1.15f, StrokeCap.Round)
}

/** The song itself: a bar for how loud each moment is. */
private fun DrawScope.drawWaveform(look: SeekTrackLook) {
    val middle = size.height / 2f
    val bar = 3.dp.toPx()
    val pitch = 5.dp.toPx()
    val count = floor((size.width + pitch - bar) / pitch).toInt().coerceAtLeast(1)
    val left = (size.width - (count * pitch - (pitch - bar))) / 2f
    val head = size.width * look.played
    val tallest = size.height * 0.92f
    val waveform = look.waveform
    for (i in 0 until count) {
        val x = left + i * pitch + bar / 2f
        val along = (i + 0.5f) / count
        // Until the song has been read the bars are a row of dots with a ripple running through.
        val level = waveform?.at(along) ?: 0f
        val ripple = 0.16f * look.energy * (waveform?.waiting(along) ?: 1f) * bump(((look.seconds * 0.7) % 1.0).toFloat() * 1.4f - 0.2f - along, 0.09f)
        val near = bump((x - head) / size.width, 0.035f)
        // The bars around the playhead dance.
        val dance = 1f + near * (0.10f + 0.16f * look.energy * sin(TAU * (look.seconds * 1.9 % 1.0).toFloat() + i * 1.7f)) + 0.12f * look.held.coerceAtLeast(0f)
        val height = (bar + (tallest - bar) * (0.05f + 0.95f * level + ripple) * dance).coerceIn(bar, size.height)
        val playedHere = ((head - (x - bar / 2f)) / bar).coerceIn(0f, 1f)
        val from = Offset(x, middle - (height - bar) / 2f)
        val to = Offset(x, middle + (height - bar) / 2f)
        // Bars make room for the playhead, which would be lost among them.
        val clear = ramp(abs(x - head), bar * 0.9f, bar * 2f)
        if (playedHere < 1f) drawLine(look.inactive, from, to, bar, StrokeCap.Round, alpha = clear)
        if (playedHere > 0f) drawLine(look.active, from, to, bar, StrokeCap.Round, alpha = playedHere * clear)
    }
    val line = lerp(2.5.dp.toPx(), 4.dp.toPx(), look.held)
    val at = inside(head, line / 2f)
    drawLine(look.active, Offset(at, line / 2f), Offset(at, size.height - line / 2f), line, StrokeCap.Round)
}

/** A row of beads: a pulse runs through the played ones and they swell around the playhead. */
private fun DrawScope.drawDots(look: SeekTrackLook) {
    val middle = size.height / 2f
    val pitch = 11.dp.toPx()
    val count = floor(size.width / pitch).toInt().coerceAtLeast(2)
    val space = size.width / count
    val head = size.width * look.played
    val small = 2.dp.toPx()
    val big = lerp(6.5f, 9f, look.held).dp.toPx()
    for (i in 0 until count) {
        val x = space * (i + 0.5f)
        val near = bump((x - head) / space, 2.2f)
        val passed = ramp(head - x, -space / 2f, space / 2f)
        val pulse = passed * look.energy * (0.5f + 0.5f * sin(TAU * ((look.seconds * 0.8) % 1.0 - i * 0.09).toFloat()))
        // The handle swallows the beads it passes.
        val clear = ramp(abs(x - head), big, big * 2.2f)
        val radius = (small * (1f + 0.35f * passed + 0.65f * pulse) + (small * 1.1f) * near) * clear
        if (passed < 1f) drawCircle(look.inactive, radius, Offset(x, middle))
        if (passed > 0f) drawCircle(look.active, radius, Offset(x, middle), alpha = passed)
    }
    drawCircle(look.active, big * (1f + 0.06f * look.energy * sin(TAU * (look.seconds * 1.6 % 1.0).toFloat())), Offset(inside(head, big), middle))
}

/** A glass tube filling with something that sloshes and bubbles. */
private fun DrawScope.drawLiquid(look: SeekTrackLook, path: Path) {
    val middle = size.height / 2f
    val height = lerp(20.dp.toPx(), 28.dp.toPx(), look.held)
    val top = middle - height / 2f
    // Never quite empty: the drop at the start shows where to grab it.
    val head = lerp(height * 0.6f, size.width, look.played)
    val swing = 1.dp.toPx() + 2.5.dp.toPx() * look.energy + 1.5.dp.toPx() * abs(look.held)
    path.capsule(size.width, height, middle)
    drawPath(path, look.inactive.copy(alpha = look.inactive.alpha * 0.8f))
    clipPath(path) {
        for (layer in 0..1) {
            // A paler edge runs ahead of the surface and follows its movement a moment later.
            val phase = (look.seconds * 0.6 % 1.0).toFloat() - if (layer == 0) 0.12f else 0f
            val ahead = if (layer == 0) 5.dp.toPx() else 0f
            path.rewind()
            path.moveTo(0f, top)
            for (k in 0..LIQUID_STEPS) {
                val down = k.toFloat() / LIQUID_STEPS
                path.lineTo(head + ahead + swing * sin(TAU * (down * 0.45f + phase)), top + height * down)
            }
            path.lineTo(0f, top + height)
            path.close()
            drawPath(path, look.active, alpha = if (layer == 0) 0.45f else 1f)
        }
        for (b in 0 until BUBBLES) {
            val life = ((look.seconds * (0.10 + 0.035 * (b % 3)) + b * 0.37) % 1.0).toFloat()
            val x = head * life
            val radius = (1.2f + 0.7f * (b % 3)).dp.toPx()
            val y = middle + height * 0.28f * sin(TAU * (life * 2f + b * 0.21f))
            val shown = look.energy * ramp(life, 0f, 0.1f) * (1f - ramp(life, 0.85f, 0.97f))
            if (shown > 0f && x < head - radius * 2f) drawCircle(Color.White, radius, Offset(x, y), alpha = 0.55f * shown)
        }
    }
    // Light on the glass.
    drawLine(
        Color.White.copy(alpha = 0.28f), Offset(height * 0.5f, top + height * 0.22f),
        Offset(size.width - height * 0.5f, top + height * 0.22f), 1.5.dp.toPx(), StrokeCap.Round,
    )
}

/** A string over the whole width: it hums while playing, bends under the finger and twangs when let go. */
private fun DrawScope.drawString(look: SeekTrackLook, path: Path) {
    val middle = size.height / 2f
    val edge = 3.dp.toPx()
    val end = size.width - edge
    val head = lerp(edge, end, look.played)
    val bend = 13.dp.toPx() * look.held
    val hum = 5.dp.toPx() * look.energy * (1f - abs(look.held)).coerceIn(0f, 1f)
    val swing = sin(TAU * (look.seconds * HUM_PER_SECOND % 1.0).toFloat())
    /** From one end of the string to the handle. */
    fun shape(from: Float, sign: Float) {
        path.rewind()
        val length = head - from
        val steps = (abs(length) / 3.dp.toPx()).toInt().coerceIn(2, 200)
        for (k in 0..steps) {
            val t = k.toFloat() / steps
            // The swells belong to the string: the handle slides along them, it doesn't reshape them.
            val along = abs(length) * t
            val swell = sin(PI.toFloat() * along / 58.dp.toPx()) * ramp(abs(length) - along, 0f, 40.dp.toPx())
            val y = middle - bend * t + hum * sign * swing * swell
            if (k == 0) path.moveTo(from, y) else path.lineTo(from + length * t, y)
        }
    }
    // The eye sees a humming string as a blur between its two extremes.
    if (end - head > 1f) {
        shape(end, sign = -0.45f)
        drawPath(path, look.inactive, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    if (head - edge > 1f) {
        shape(edge, sign = -1f)
        drawPath(path, look.active, alpha = 0.32f, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        shape(edge, sign = 1f)
        drawPath(path, look.active, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    for (x in floatArrayOf(edge, end)) drawCircle(if (x <= head) look.active else look.inactive.copy(alpha = 0.5f), edge, Offset(x, middle))
    drawCircle(look.active, lerp(7.dp.toPx(), 9.dp.toPx(), look.held.coerceIn(0f, 1f)), Offset(head, middle - bend))
}

/** 1 at 0, falling to nothing a few [width]s away. */
private fun bump(distance: Float, width: Float): Float {
    val t = distance / width
    return exp(-t * t)
}

/** From 0 to 1, going a little past 1 before settling. */
private fun overshoot(t: Float): Float {
    val back = t - 1f
    return 1f + back * back * (2.7f * back + 1.7f)
}

/** As tall as Material's slider handle, so the seek bar takes the same room in every style. */
internal val SEEK_TRACK_HEIGHT = 44.dp

private const val TAU = (2 * PI).toFloat()
private const val GROW_MS = 900
private const val TRACK_ALPHA = 0.36f
private const val LIQUID_STEPS = 14
private const val BUBBLES = 6
private const val HUM_PER_SECOND = 2.6
