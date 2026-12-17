package com.pbm.player.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

// Shared motion values, so screens move alike. Extension point: tune the app's feel here.

/** Material 3 "emphasized" easing: quick start, long gentle settle. For things entering. */
val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

/** Material 3 "emphasized accelerate": for things leaving the screen. */
val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

/** Durations (ms) for screen-sized motion. */
const val MOTION_LONG = 400
const val MOTION_MEDIUM = 300
const val MOTION_SHORT = 150

/**
 * Shrinks the element a little while [interactionSource] is pressed and springs it back, so
 * buttons answer the touch itself, not only the release. Pass the same interaction source to the
 * button.
 */
@Composable
fun Modifier.pressScale(interactionSource: InteractionSource, pressedScale: Float = 0.88f): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "pressScale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * A playback position that moves smoothly between the player's periodic updates (about every
 * half second) instead of jumping: small forward steps are animated linearly over the update
 * interval; seeks, song changes and pauses snap.
 */
@Composable
fun rememberSmoothPosition(positionMs: Long, updateIntervalMs: Int = 500): State<Float> {
    val position = remember { Animatable(positionMs.toFloat()) }
    LaunchedEffect(positionMs) {
        val step = positionMs - position.targetValue
        if (step > 0 && step <= updateIntervalMs * 3) {
            position.animateTo(positionMs.toFloat(), tween(updateIntervalMs, easing = LinearEasing))
        } else {
            position.snapTo(positionMs.toFloat())
        }
    }
    return position.asState()
}

/**
 * Where playback is now, for decisions that must agree with the player (e.g. whether "previous"
 * restarts the song): the player's last report [positionMs] plus, while [isPlaying], the time
 * since it arrived, at most [updateIntervalMs] (the player reports about that often). Call the
 * returned function when the answer is needed; reading it doesn't recompose.
 */
@Composable
fun rememberLivePosition(positionMs: Long, isPlaying: Boolean, updateIntervalMs: Int = 500): () -> Long {
    val reportedAt = remember(positionMs, isPlaying) { SystemClock.elapsedRealtime() }
    return {
        if (!isPlaying) {
            positionMs
        } else {
            positionMs + (SystemClock.elapsedRealtime() - reportedAt).coerceIn(0L, updateIntervalMs.toLong())
        }
    }
}
