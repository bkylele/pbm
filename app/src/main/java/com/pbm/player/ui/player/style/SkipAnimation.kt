package com.pbm.player.ui.player.style

import androidx.annotation.StringRes
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import com.pbm.player.R
import com.pbm.player.ui.components.Emphasized
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin

/**
 * How one cover gives way to the next. Every animation is a function of one number, the cover's
 * distance from the page being shown ([pose]), so the same code follows the finger during a swipe,
 * plays after a button skip, springs back when a swipe is let go, and runs backwards for
 * "previous".
 */
enum class SkipAnimation(
    @param:StringRes val label: Int,
    /**
     * How far the finger moves for one song, in cover widths, chosen so that the cover starts out
     * moving about as fast as the finger. Null when it depends on the space around the cover.
     */
    internal val dragSpan: Float?,
    /** Covers of songs further ahead that show behind or beside the next one. */
    internal val coversAhead: Int = 1,
    /** Bounces a little when it settles; a swipe's speed carries over into it. */
    internal val springy: Boolean = true,
    private val stiffness: Float = 210f,
    private val damping: Float = 0.78f,
) {
    Slide(R.string.skip_slide, dragSpan = null, springy = false),
    CardDeck(R.string.skip_deck, dragSpan = 2.6f, coversAhead = 3, stiffness = 70f, damping = 0.85f),
    Carousel(R.string.skip_carousel, dragSpan = 0.95f, coversAhead = 2),
    CoverFlow(R.string.skip_cover_flow, dragSpan = 0.75f, coversAhead = 3),
    Jukebox(R.string.skip_jukebox, dragSpan = 0.95f, coversAhead = 2, stiffness = 170f, damping = 0.68f),
    RecordCrate(R.string.skip_crate, dragSpan = 1.2f, coversAhead = 3, stiffness = 105f, damping = 0.8f),
    Flip(R.string.skip_flip, dragSpan = 1.5f, stiffness = 140f, damping = 0.72f),
    Cube(R.string.skip_cube, dragSpan = 1f, stiffness = 190f, damping = 0.86f),
    Vortex(R.string.skip_vortex, dragSpan = 1.4f, stiffness = 120f, damping = 0.82f),
    ;

    /** How the covers move once the finger lifts, or after a button skip. */
    internal val settle: AnimationSpec<Float>
        get() = if (springy) spring(damping, stiffness, visibilityThreshold = 0.0005f) else tween(SLIDE_MS, easing = Emphasized)
}

/** Where and how one cover is drawn. Lengths are in cover widths, from the middle of the cover's place. */
internal class CoverPose {
    var x = 0f
    var y = 0f
    var scale = 1f
    var rotationX = 0f
    var rotationY = 0f
    var rotationZ = 0f
    var pivotX = 0.5f
    var pivotY = 0.5f
    var alpha = 1f
    /** Drawn above covers with a lower one. */
    var z = 0f
    /** Strength of the shadow it casts, from 0 to 1. Android can't draw one for a cover tilted in depth. */
    var shadow = 0f
    /** How much darker the cover is for being further away or turned from the light, from 0 to 1. */
    var shade = 0f

    fun reset() {
        x = 0f; y = 0f; scale = 1f; rotationX = 0f; rotationY = 0f; rotationZ = 0f
        pivotX = 0.5f; pivotY = 0.5f; alpha = 1f; z = 0f; shade = 0f; shadow = 0f
    }
}

/**
 * Fills [pose] for a cover [offset] songs after the one shown: 0 is the current cover, 1 the next,
 * -1 the previous, and fractions are in between. [slideDistance] is how far apart two covers are
 * for one to be just out of sight, and [round] whether the cover can roll. Written into an existing
 * object because it runs for every cover on every frame.
 */
internal fun SkipAnimation.pose(offset: Float, pose: CoverPose, slideDistance: Float = 1.1f, round: Boolean = false) {
    pose.reset()
    val distance = abs(offset)
    val side = sign(offset)
    // How far the cover has gone away to the "previous" side.
    val gone = (-offset).coerceIn(0f, 1f)
    when (this) {
        SkipAnimation.Slide -> pose.x = offset * slideDistance

        // The top card is pulled out to the side, then slides back in under the deck.
        SkipAnimation.CardDeck -> if (offset >= 0f) {
            pose.scale = DECK_SCALE * (1f - 0.045f * offset)
            pose.rotationZ = deckTilt(offset)
            pose.x = 0.012f * offset
            pose.y = -deckStep(round) * offset
            pose.shade = 0.10f * offset
            pose.alpha = 1f - ramp(offset, 2f, 3f)
            pose.shadow = 1f
            pose.z = -offset
        } else {
            // It is back under the deck a little early, while the last of the movement still runs:
            // it may only disappear once the other cards hide it.
            val way = if (gone < 0.5f) gone else 0.5f + 0.5f * arrive((gone - 0.5f) / (DECK_BACK_AT - 0.5f))
            val swing = sin(PI.toFloat() * way)
            val back = smooth(way)
            pose.x = -1.02f * swing + 0.024f * back
            pose.y = -0.05f * swing - 2f * deckStep(round) * back
            pose.rotationZ = -13f * swing + deckTilt(2f) * back
            // Lifted towards the viewer on the way out, small again behind the others.
            pose.scale = lerp(DECK_SCALE, DECK_SCALE * 0.91f, back) + 0.05f * swing * (1f - way)
            pose.shade = 0.2f * back
            pose.alpha = 1f - ramp(gone, DECK_BACK_AT, 1f)
            pose.shadow = 1f - ramp(gone, 0.75f, DECK_BACK_AT)
            pose.z = if (gone < 0.5f) 1f else -5f
        }

        // Covers stand on a ring that turns.
        SkipAnimation.Carousel -> {
            val angle = offset * RING_STEP
            val depth = 1f - cos(angle)
            pose.x = 0.68f * sin(angle) / sin(RING_STEP)
            pose.scale = 0.80f / (1f + 0.75f * depth)
            pose.rotationY = 38f * offset.coerceIn(-1.5f, 1.5f)
            pose.shade = 0.30f * distance.coerceAtMost(1.5f)
            pose.alpha = 1f - ramp(distance, 1f, 1.7f)
            pose.shadow = 1f - ramp(distance, 0f, 0.07f)
            pose.z = -distance
        }

        // The current cover faces you; the others stand at an angle, packed closely on both sides.
        SkipAnimation.CoverFlow -> {
            val turned = distance.coerceAtMost(1f)
            // Halfway, the two covers changing places just touch.
            pose.x = side * (0.60f * turned * (1.15f - 0.15f * turned) + 0.17f * (distance - turned))
            pose.rotationY = -side * 58f * smooth(turned)
            pose.scale = lerp(0.80f, 0.68f, smooth(turned))
            pose.shade = 0.30f * turned + 0.12f * (distance - turned)
            pose.alpha = 1f - ramp(distance, 2.2f, 3f)
            pose.shadow = 1f - ramp(distance, 0f, 0.07f)
            pose.z = -distance
        }

        // Discs sit around a big wheel below; it turns, and the chosen one is lifted out.
        SkipAnimation.Jukebox -> {
            val angle = offset * if (round) WHEEL_STEP_ROUND else WHEEL_STEP
            val lifted = 1f - smooth(distance.coerceAtMost(1f))
            pose.x = WHEEL_RADIUS * sin(angle)
            pose.y = WHEEL_RADIUS * (1f - cos(angle)) - 0.07f * lifted
            pose.rotationZ = if (round) offset * 160f else offset * 23f
            pose.scale = lerp(0.60f, 0.84f, lifted)
            pose.shade = 0.35f * (1f - lifted)
            pose.alpha = 1f - ramp(distance, 1.3f, 1.9f)
            pose.shadow = 1f
            pose.z = -distance
        }

        // Flipping through a crate: the front record falls towards you and the next one hops up.
        SkipAnimation.RecordCrate -> if (offset >= 0f) {
            val hop = sin(PI.toFloat() * offset.coerceAtMost(1f))
            pose.y = CRATE_FRONT - 0.10f * offset - 0.05f * hop * hop
            pose.scale = 0.82f * (1f - 0.06f * offset)
            pose.pivotY = 1f
            pose.shade = 0.16f * offset
            pose.alpha = 1f - ramp(offset, 2f, 3f)
            pose.shadow = 1f
            pose.z = -offset
        } else {
            // Faster and faster, like anything that falls, and solid until it lies flat, when
            // there is nothing left to see of it.
            val time = (gone / 0.85f).coerceAtMost(1f)
            val fallen = time * (0.45f + 0.55f * time)
            pose.y = CRATE_FRONT
            pose.scale = 0.82f
            pose.pivotY = 1f
            pose.rotationX = -90f * fallen
            pose.shade = 0.55f * fallen
            pose.alpha = if (fallen < 0.99f) 1f else 0f
            pose.shadow = 1f - ramp(gone, 0f, 0.12f)
            pose.z = 1f
        }

        // Two sides of one card.
        SkipAnimation.Flip -> {
            val turn = offset.coerceIn(-1f, 1f)
            pose.rotationY = 180f * turn
            pose.scale = 1f - 0.16f * sin(PI.toFloat() * abs(turn))
            pose.shade = 0.45f * sin(PI.toFloat() * abs(turn).coerceAtMost(0.5f))
            pose.alpha = if (abs(turn) < 0.5f) 1f else 0f
            pose.z = -distance
        }

        // Neighboring sides of a cube, sharing an edge.
        SkipAnimation.Cube -> {
            val turn = offset.coerceIn(-1f, 1f)
            pose.x = offset
            pose.rotationY = 90f * turn
            pose.pivotX = if (offset > 0f) 0f else 1f
            // It backs away a little to turn, by the same for both sides, which keeps them joined.
            pose.scale = 1f - 0.10f * sin(PI.toFloat() * abs(turn))
            pose.shade = 0.55f * abs(turn)
            pose.alpha = if (abs(turn) < 0.99f) 1f else 0f
            pose.z = -distance
        }

        // The old cover is sucked into the middle, spinning, and uncovers the next one.
        SkipAnimation.Vortex -> if (offset >= 0f) {
            val ahead = offset.coerceAtMost(1f)
            pose.scale = lerp(1f, 0.62f, ahead)
            pose.rotationZ = 28f * ahead
            pose.shade = 0.35f * ahead
            // Hidden behind the current cover until that one has shrunk enough to show it.
            pose.alpha = 1f - ramp(ahead, 0.7f, 1f)
            pose.shadow = 1f - ramp(ahead, 0f, 0.4f)
            pose.z = -offset
        } else {
            pose.scale = 1f - 0.96f * smooth(gone)
            pose.rotationZ = -300f * gone * gone
            pose.alpha = 1f - ramp(gone, 0.65f, 0.85f)
            pose.shadow = pose.alpha
            pose.z = 1f
        }
    }
}

/** A deck dealt by hand: each card lies a little askew, and straightens as it reaches the top. */
private fun deckTilt(depth: Float): Float {
    val index = depth.toInt().coerceIn(0, DECK_TILTS.lastIndex - 1)
    return lerp(DECK_TILTS[index], DECK_TILTS[index + 1], smooth((depth - index).coerceIn(0f, 1f)))
}

/** How far each card sticks out above the one in front. Discs show no corners, so they need more. */
private fun deckStep(round: Boolean) = if (round) 0.055f else 0.035f

private val DECK_TILTS = floatArrayOf(0f, 4.5f, -4f, 3f)
private const val DECK_SCALE = 0.86f
/** How far through a skip the top card has arrived at the bottom of the deck. */
private const val DECK_BACK_AT = 0.86f
private const val CRATE_FRONT = -0.03f
private const val RING_STEP = 0.9f
private const val WHEEL_STEP = 0.4f
/** Discs can sit closer together than squares without touching. */
private const val WHEEL_STEP_ROUND = 0.34f
private const val WHEEL_RADIUS = 2.2f
private const val SLIDE_MS = 260

internal fun lerp(from: Float, to: Float, fraction: Float) = from + (to - from) * fraction

/** 0 at 0 and 1 at 1, starting and ending gently. */
internal fun smooth(t: Float) = t * t * (3f - 2f * t)

/** From 0 to 1, carrying on at the speed a card is pulled out with and coming to a gentle stop. */
private fun arrive(fraction: Float): Float {
    val t = fraction.coerceAtMost(1f)
    return 2f * (DECK_BACK_AT - 0.5f) * t * (1f - t) * (1f - t) + smooth(t)
}

/** Goes gently from 0 at [from] to 1 at [to]. */
internal fun ramp(value: Float, from: Float, to: Float) = smooth(((value - from) / (to - from)).coerceIn(0f, 1f))
