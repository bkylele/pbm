package com.pbm.player.ui.player.style

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

// Cover outlines that move while music plays. Each rebuilds the given path for one moment, so a
// frame allocates nothing.

private const val TAU = (2 * PI).toFloat()

/**
 * A rounded square whose edge is a wave running around it. [phase] (0 to 1) moves the wave by one
 * wavelength; [swell] (0 to 1) is how high it is, from calm to full.
 */
internal fun wavySquare(path: Path, size: Size, phase: Float, swell: Float) {
    val side = size.minDimension
    val amplitude = side * lerp(WAVE_CALM, WAVE_FULL, swell)
    // The outermost crest just touches the cover's own square.
    val half = side / 2f - side * WAVE_FULL
    val corner = half * 0.42f
    val straight = 2f * (half - corner)
    val arc = corner * TAU / 4f
    val perimeter = 4f * (straight + arc)
    smoothLoop(path, size, WAVY_POINTS) { i, out ->
        val along = i.toFloat() / WAVY_POINTS
        val quarter = (along * 4f).toInt().coerceAtMost(3)
        val distance = along * perimeter - quarter * (straight + arc)
        // One straight edge and the corner after it, for the top side; the rest are quarter turns.
        val x: Float
        val y: Float
        val normal: Float
        if (distance <= straight) {
            x = -half + corner + distance
            y = -half
            normal = -TAU / 4f
        } else {
            normal = -TAU / 4f + (distance - straight) / corner
            x = half - corner + corner * cos(normal)
            y = -half + corner + corner * sin(normal)
        }
        val wave = amplitude * sin(TAU * (along * WAVES - phase))
        val px = x + wave * cos(normal)
        val py = y + wave * sin(normal)
        when (quarter) {
            0 -> out.set(px, py)
            1 -> out.set(-py, px)
            2 -> out.set(-px, -py)
            else -> out.set(py, -px)
        }
    }
}

/** A round cookie with a scalloped edge, turned by [turn] (0 to 1 is all the way round). */
internal fun cookie(path: Path, size: Size, turn: Float) {
    val radius = size.minDimension / 2f
    smoothLoop(path, size, ROUND_POINTS) { i, out ->
        val angle = TAU * i / ROUND_POINTS
        val r = radius * lobes(angle - TAU * turn, 12, 0.045f)
        out.set(r * cos(angle), r * sin(angle))
    }
}

/**
 * One shape turning into the next, over and over, slowly rotating: a flower, a cookie, a soft
 * square, ... [seconds] is the time of the motion so far.
 */
internal fun morphing(path: Path, size: Size, seconds: Double) {
    val radius = size.minDimension / 2f * MORPH_ROOM
    val step = seconds / MORPH_SECONDS
    val from = (step % MORPH_SHAPES).toInt()
    val to = (from + 1) % MORPH_SHAPES
    // Holds each shape for a moment, then flows into the next with a slight overshoot.
    val blend = overshoot(smooth(((step % 1.0).toFloat() - MORPH_HOLD).coerceAtLeast(0f) / (1f - MORPH_HOLD)), MORPH_OVERSHOOT)
    val turn = (seconds * MORPH_TURN % 1.0).toFloat() * TAU
    smoothLoop(path, size, ROUND_POINTS) { i, out ->
        val angle = TAU * i / ROUND_POINTS
        val local = angle - turn
        val r = radius * lerp(morphShape(from, local), morphShape(to, local), blend)
        out.set(r * cos(angle), r * sin(angle))
    }
}

/** Distance of the edge from the middle at [angle] (at most 1) for each shape [morphing] visits. */
private fun morphShape(index: Int, angle: Float): Float = when (index) {
    0 -> lobes(angle, 9, 0.05f)
    1 -> lobes(angle, 4, 0.12f)
    2 -> SOFT_SQUARE_SCALE * (abs(cos(angle)).pow(4) + abs(sin(angle)).pow(4)).pow(-0.25f)
    3 -> lobes(angle, 12, 0.055f)
    4 -> lobes(angle, 5, 0.075f)
    else -> lobes(angle, 2, 0.09f)
}

private fun lobes(angle: Float, count: Int, depth: Float) = 1f - depth + depth * cos(count * angle)

/** From 0 to 1, going a little past 1 before settling; the larger [amount], the further past. */
internal fun overshoot(t: Float, amount: Float): Float {
    val back = t - 1f
    return 1f + back * back * ((amount + 1f) * back + amount)
}

internal class LoopPoint {
    var x = 0f
    var y = 0f
    fun set(x: Float, y: Float) { this.x = x; this.y = y }
}

/** A closed curve through [count] points around the middle of [size], without corners at the points. */
private inline fun smoothLoop(path: Path, size: Size, count: Int, point: (Int, LoopPoint) -> Unit) {
    val centerX = size.width / 2f
    val centerY = size.height / 2f
    val out = LoopPoint()
    point(count - 1, out)
    var previousX = out.x
    var previousY = out.y
    point(0, out)
    path.rewind()
    path.moveTo(centerX + (previousX + out.x) / 2f, centerY + (previousY + out.y) / 2f)
    previousX = out.x
    previousY = out.y
    for (i in 1..count) {
        point(i % count, out)
        path.quadraticTo(
            centerX + previousX, centerY + previousY,
            centerX + (previousX + out.x) / 2f, centerY + (previousY + out.y) / 2f,
        )
        previousX = out.x
        previousY = out.y
    }
    path.close()
}

private const val WAVES = 24
private const val WAVY_POINTS = WAVES * 12
private const val ROUND_POINTS = 180
private const val WAVE_CALM = 0.011f
private const val WAVE_FULL = 0.02f

private const val MORPH_SHAPES = 6
private const val MORPH_SECONDS = 2.6
private const val MORPH_HOLD = 0.55f
private const val MORPH_TURN = 0.045
/** Leaves room for the overshoot inside the cover's place, where the edge would be cut off. */
private const val MORPH_ROOM = 0.985f
private const val MORPH_OVERSHOOT = 1.4f

/** Fits the soft square's corners, its furthest points, into the cover's place. */
private const val SOFT_SQUARE_SCALE = 0.8409f
